package org.las.log.platform.entry;

import static org.las.log.platform.entry.EntryTransactions.require;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Wakes use local evidence only. Retry metadata and maintenance never commit a failed grant. */
final class DeferredInvitationActivation {
    // Preserve the operational log category used for backlog and retry alerts.
    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(PlatformEntryService.class);
    private final EntryMapper mapper;
    private final EntryTransactions tx;
    private final InvitationTerms terms;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final TransactionTemplate activationTransaction;
    private volatile boolean activationEnabled = true;
    private Instant nextBacklogReport =
            Instant.MIN; // Only advanced by the non-overlapping retention tick.

    DeferredInvitationActivation(
            EntryMapper mapper,
            EntryTransactions tx,
            InvitationTerms terms,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.tx = tx;
        this.terms = terms;
        this.access = access;
        this.sessions = sessions;
        activationTransaction = new TransactionTemplate(transactions);
        activationTransaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        activationTransaction.setTimeout(5);
    }

    void pause() {
        activationEnabled = false;
    }

    void resume() {
        activationEnabled = true;
    }

    void wake(
            EntryActor actor, UUID requestedPrincipal, UUID requestedInvitation, String requestId) {
        if (!activationEnabled) return;
        try {
            var observed = access.currentLocal(actor.subject());
            var candidates =
                    withWake(
                            actor,
                            observed,
                            false,
                            () -> candidates(actor, requestedPrincipal, requestedInvitation));
            for (var candidate : candidates) {
                try {
                    withWake(
                            actor,
                            observed,
                            true,
                            () -> {
                                activateOne(actor, candidate, requestId);
                                return null;
                            });
                } catch (RuntimeException failure) {
                    try {
                        scheduleRetry(
                                candidate, failure instanceof InvitationTerms.EvidenceConflict);
                    } catch (RuntimeException unavailable) {
                        LOG.warn("Invitation activation retry metadata unavailable");
                    }
                }
            }
        } catch (ApiException | SsoStateUnavailableException ineligible) {
            // A later eligible wake may have current evidence; no refresh or detached
            // authorization.
        } catch (RuntimeException unavailable) {
            LOG.warn("Invitation activation wake unavailable");
        }
    }

    private List<EntryMapper.Deferred> candidates(
            EntryActor actor, UUID requestedPrincipal, UUID requestedInvitation) {
        UUID principal = tx.ownPrincipal(actor);
        if ((requestedPrincipal != null && !principal.equals(requestedPrincipal))
                || !mapper.peopleReady(principal)) return List.of();
        if (requestedInvitation == null) return mapper.dueDeferred(principal, tx.now(), 4);
        var exact = mapper.deferred(requestedInvitation, principal);
        return exact != null
                        && "PENDING".equals(exact.state())
                        && "RETRY".equals(exact.reason())
                        && !tx.now().isBefore(exact.nextAttemptAt())
                ? List.of(exact)
                : List.of();
    }

    private <T> T withWake(
            EntryActor actor, SsoAccessObservation observed, boolean exclusive, Supplier<T> work) {
        if (!actor.issuer().equals(observed.issuer())
                || observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new SsoStateUnavailableException();
        return access.withCurrentForWake(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject())
                                            || mapper.pinLoginEpoch(
                                                            login.loginId(),
                                                            login.processGeneration(),
                                                            observed.state().stateEpoch())
                                                    != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!(exclusive ? mapper.exclusiveGate() : mapper.shareGate()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                    return work.get();
                                }));
    }

    private void activateOne(EntryActor actor, EntryMapper.Deferred candidate, String requestId) {
        var invitation = mapper.lockInvitation(candidate.invitationId());
        var bundle = mapper.lockDeferred(candidate.invitationId(), candidate.principalId());
        if (invitation == null
                || bundle == null
                || !"PENDING".equals(bundle.state())
                || bundle.revision() != candidate.revision()) return;
        if (expired(bundle)) {
            finish(bundle, "CLOSED", "DEADLINE");
            return;
        }
        UUID principal = tx.ownPrincipal(actor);
        if (!bundle.principalId().equals(principal) || !mapper.peopleReady(principal)) return;
        terms.verifySeal(invitation, bundle);
        if (mapper.hasInvitationSource(invitation.id(), principal))
            throw new InvitationTerms.EvidenceConflict();
        boolean scoped = invitation.kind().equals("SCOPED_VISITOR");
        var consent =
                scoped
                        ? List.<MemberInvitationOwner.Consent>of()
                        : terms.deferredConsents(invitation.id(), principal);
        if (!scoped && !terms.changedConsents(invitation.id(), consent).isEmpty()) {
            Instant time = tx.now();
            require(
                    mapper.updateDeferred(
                            invitation.id(),
                            principal,
                            bundle.revision(),
                            "PENDING",
                            "CONSENT_STALE",
                            time,
                            0,
                            time,
                            null));
            UUID event =
                    tx.audit(
                            actor,
                            "INVITATION_BUNDLE_CONSENT_STALE",
                            invitation.id(),
                            "SUCCEEDED",
                            "CONSENT_STALE",
                            null,
                            null,
                            requestId,
                            time);
            require(mapper.publish(event, principal, "INVITATION_BUNDLE_CONSENT_STALE", time));
            tx.commitBefore(bundle.activateBefore());
            return;
        }
        if (scoped) terms.visitorGrants().apply(actor, principal, invitation.id(), requestId);
        else terms.memberOwner().apply(actor, principal, invitation.issue(), consent, requestId);
        Instant time = tx.now();
        UUID event =
                tx.audit(
                        actor,
                        "INVITATION_BUNDLE_APPLIED",
                        invitation.id(),
                        "SUCCEEDED",
                        "APPLIED",
                        null,
                        null,
                        requestId,
                        time);
        require(mapper.publish(event, principal, "INVITATION_BUNDLE_APPLIED", time));
        if (!principal.equals(invitation.issuerId()))
            require(
                    mapper.publish(
                            event, invitation.issuerId(), "INVITATION_BUNDLE_APPLIED", time));
        finish(bundle, "APPLIED", "APPLIED");
        if (scoped) terms.visitorGrants().recheck(invitation.id());
        else terms.memberOwner().recheck(invitation.id(), principal, consent);
        tx.commitBefore(bundle.activateBefore());
    }

    boolean expired(EntryMapper.Deferred bundle) {
        return bundle.activateBefore() != null && !tx.now().isBefore(bundle.activateBefore());
    }

    private void finish(EntryMapper.Deferred bundle, String state, String reason) {
        Instant time = tx.now();
        require(
                mapper.updateDeferred(
                        bundle.invitationId(),
                        bundle.principalId(),
                        bundle.revision(),
                        state,
                        reason,
                        time,
                        0,
                        null,
                        time));
        mapper.deleteDeferredConsents(bundle.invitationId(), bundle.principalId());
    }

    private void scheduleRetry(EntryMapper.Deferred candidate, boolean conflict) {
        activationTransaction.executeWithoutResult(
                status -> {
                    mapper.boundDeferredWait();
                    if (!mapper.exclusiveGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var bundle =
                            mapper.lockDeferred(candidate.invitationId(), candidate.principalId());
                    if (bundle == null
                            || !"PENDING".equals(bundle.state())
                            || bundle.revision() != candidate.revision()) return;
                    if (expired(bundle)) {
                        finish(bundle, "CLOSED", "DEADLINE");
                        return;
                    }
                    int attempt = Math.min(bundle.attemptCount() + 1, 11);
                    Instant time = tx.now();
                    if (conflict)
                        LOG.warn(
                                "Invitation bundle isolated because sealed authority or prior sources could not be reconciled");
                    require(
                            mapper.updateDeferred(
                                    bundle.invitationId(),
                                    bundle.principalId(),
                                    bundle.revision(),
                                    "PENDING",
                                    conflict ? "EVIDENCE_CONFLICT" : "RETRY",
                                    time,
                                    attempt,
                                    time.plusSeconds(15L << (attempt - 1)),
                                    null));
                });
    }

    void closeExpiredBundles() {
        activationTransaction.executeWithoutResult(
                status -> {
                    mapper.boundDeferredWait();
                    if (mapper.exclusiveGate()
                            && mapper.closeDeferredBatch(tx.now(), 64, false) == 64)
                        LOG.warn("Invitation deadline sweep reached its batch limit");
                });
        Instant time = tx.now();
        if (time.isBefore(nextBacklogReport)) return;
        nextBacklogReport = time.plusSeconds(60);
        final int sampleLimit = 257;
        var backlog = mapper.deferredBacklog(sampleLimit);
        if (backlog.sampled() != 0)
            LOG.info(
                    "Invitation backlog sampled={}, capped={}, retrying={}, oldestAgeSeconds={}",
                    backlog.sampled(),
                    backlog.sampled() == sampleLimit,
                    backlog.retrying(),
                    java.time.Duration.between(backlog.oldest(), time).toSeconds());
    }

    void closeUnverifiedRestoredBundles() {
        for (int passes = 0; passes < 10000; passes++) {
            int closed =
                    activationTransaction.execute(
                            status -> {
                                mapper.boundDeferredWait();
                                if (!mapper.exclusiveGate())
                                    throw new ApiException(
                                            ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                return mapper.closeDeferredBatch(tx.now(), 64, true);
                            });
            if (closed == 0) return;
        }
        throw new IllegalStateException(
                "Invitation restore reconciliation exceeded startup budget");
    }
}
