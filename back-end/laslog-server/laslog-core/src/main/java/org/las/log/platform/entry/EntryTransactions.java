package org.las.log.platform.entry;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Browser login, optional recent password and the platform gate, in acquisition order. */
final class EntryTransactions {
    enum Policy {
        ORDINARY_SHARED,
        QUALIFIED_SHARED,
        QUALIFIED_EXCLUSIVE,
        RECENT_EXCLUSIVE
    }

    private final EntryMapper mapper;
    private final Clock clock;
    private final BrowserLoginAuthority browser;
    private final PasswordEvidenceCustody passwords;
    private final TransactionTemplate auditTransaction;

    EntryTransactions(
            EntryMapper mapper,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            Clock clock,
            PlatformTransactionManager transactions,
            PasswordEvidenceCustody passwords) {
        this.mapper = mapper;
        this.clock = clock;
        this.passwords = passwords;
        browser = new BrowserLoginAuthority(mapper, sessions, access);
        auditTransaction = new TransactionTemplate(transactions);
        auditTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    <T> T run(
            EntryActor actor,
            String action,
            UUID target,
            String requestId,
            Policy policy,
            Supplier<T> work) {
        try {
            return switch (policy) {
                case ORDINARY_SHARED -> browser.ordinary(actor, () -> shared(work));
                case QUALIFIED_SHARED -> browser.qualified(actor, () -> shared(work));
                case QUALIFIED_EXCLUSIVE -> browser.qualified(actor, () -> exclusive(work));
                case RECENT_EXCLUSIVE ->
                        browser.qualified(
                                actor, () -> withRecentPassword(actor, () -> exclusive(work)));
            };
        } catch (ApiException denied) {
            recordFailure(actor, action, target, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException unavailable) {
            recordFailure(actor, action, target, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException failure) {
            recordFailure(
                    actor,
                    action,
                    target,
                    requestId,
                    "UNAVAILABLE",
                    "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private <T> T shared(Supplier<T> work) {
        if (!mapper.shareGate())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return work.get();
    }

    private <T> T exclusive(Supplier<T> work) {
        if (!mapper.exclusiveGate())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return work.get();
    }

    private <T> T withRecentPassword(EntryActor actor, Supplier<T> command) {
        if (passwords == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        try {
            return passwords.withRecent(actor.login(), command);
        } catch (SecurityStateException required) {
            throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        }
    }

    UUID ownPrincipal(EntryActor actor) {
        var identity = mapper.findPrincipal(actor.issuer(), actor.subject());
        if (identity == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        checkPrincipal(identity);
        checkProfile(mapper.profile(identity.id()));
        return identity.id();
    }

    void checkPrincipal(EntryMapper.Principal principal) {
        checkPrincipal(principal.terminal() || mapper.profileSuppressed(principal.id()));
    }

    static void checkPrincipal(boolean denied) {
        if (denied) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
    }

    static void checkProfile(EntryMapper.Profile profile) {
        if (profile != null && profile.suspended())
            throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    void commitBefore(Instant deadline) {
        if (deadline == null) return;
        Runnable check =
                () -> {
                    if (!now().isBefore(deadline))
                        throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
                };
        check.run();
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        check.run();
                    }
                });
    }

    UUID audit(
            EntryActor actor,
            String action,
            UUID target,
            String outcome,
            String reason,
            String before,
            String after,
            String requestId,
            Instant now) {
        UUID id = org.las.log.api.BusinessIds.at(now);
        require(
                mapper.audit(
                        new PlatformJournal.Audit(
                                id,
                                actor.issuer(),
                                actor.subject(),
                                action,
                                target,
                                outcome,
                                reason,
                                before,
                                after,
                                requestId,
                                now,
                                "SUCCEEDED".equals(outcome)
                                        ? now.atOffset(java.time.ZoneOffset.UTC)
                                                .plusYears(2)
                                                .toInstant()
                                        : now.plusSeconds(90 * 86400L))));
        return id;
    }

    void recordFailure(
            EntryActor actor,
            String action,
            UUID target,
            String requestId,
            String outcome,
            String reason) {
        try {
            auditTransaction.execute(
                    status -> {
                        audit(actor, action, target, outcome, reason, null, null, requestId, now());
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
