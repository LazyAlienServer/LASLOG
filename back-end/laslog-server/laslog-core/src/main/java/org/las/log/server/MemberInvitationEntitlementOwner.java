package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.*;

/**
 * Sealed administrator authority plus explicit recipient rules, in the invitation's existing
 * transaction.
 */
public final class MemberInvitationEntitlementOwner implements MemberInvitationOwner {
    private final MemberInvitationMapper mapper;
    private final EntryMapper entry;
    private final ServerMapper servers;
    private final RuleAcceptanceMapper acceptances;
    private final WhitelistApplicationMapper applications;
    private final WhitelistReviewMapper entitlements;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final BanPolicy bans;
    private final Clock clock;

    public MemberInvitationEntitlementOwner(
            MemberInvitationMapper mapper,
            EntryMapper entry,
            ServerMapper servers,
            RuleAcceptanceMapper acceptances,
            WhitelistApplicationMapper applications,
            WhitelistReviewMapper entitlements,
            WhitelistEntitlementLifecycle lifecycle,
            BanPolicy bans,
            Clock clock) {
        this.mapper = mapper;
        this.entry = entry;
        this.servers = servers;
        this.acceptances = acceptances;
        this.applications = applications;
        this.entitlements = entitlements;
        this.lifecycle = lifecycle;
        this.bans = bans;
        this.clock = clock;
    }

    @Override
    public void capture(UUID invitation, List<Grant> grants, String reason) {
        transaction();
        var source = entry.invitation(invitation);
        if (source == null || !source.kind().equals("MEMBER_INVITATION") || grants.isEmpty())
            unavailable();
        for (var grant : grants) checkIssue(grant);
        require(
                mapper.insertSeal(
                        new MemberInvitationMapper.Seal(
                                invitation, source.issuerId(), reason, grants.size())));
        for (var grant : grants)
            require(
                    mapper.insertSnapshot(
                            new MemberInvitationMapper.Snapshot(
                                    invitation, grant.serverId(), grant.expiresAt())));
    }

    @Override
    public void recheckIssue(UUID invitation, List<Grant> grants) {
        transaction();
        var rows = rows(invitation);
        if (rows.size() != grants.size()) unavailable();
        for (var grant : grants) {
            if (rows.stream()
                    .noneMatch(
                            r ->
                                    r.serverId().equals(grant.serverId())
                                            && Objects.equals(r.expiresAt(), grant.expiresAt())))
                unavailable();
            checkIssue(grant);
        }
    }

    private void checkIssue(Grant grant) {
        var row = usable(grant.serverId(), grant.expiresAt());
        long expected = number(grant.expectedServerRevision(), false);
        if (row.revision() != expected) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    @Override
    public List<Offer> offers(UUID invitation) {
        transaction();
        return rows(invitation).stream()
                .map(
                        snapshot -> {
                            var server = servers.share(snapshot.serverId());
                            boolean usable =
                                    server != null
                                            && server.state().equals("ACTIVE")
                                            && server.rulesId() != null
                                            && (snapshot.expiresAt() == null
                                                    || now().isBefore(snapshot.expiresAt()));
                            if (!usable)
                                return new Offer(
                                        snapshot.serverId(),
                                        snapshot.expiresAt(),
                                        false,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null);
                            var rules = servers.rules(server.rulesId());
                            if (rules == null) unavailable();
                            return new Offer(
                                    server.id(),
                                    snapshot.expiresAt(),
                                    true,
                                    server.name(),
                                    Long.toString(server.revision()),
                                    server.rulesId(),
                                    Long.toString(server.rulesVersion()),
                                    rules.body());
                        })
                .toList();
    }

    @Override
    public void preflight(
            EntryActor actor,
            UUID principal,
            EntryMapper.Invitation invitation,
            List<Consent> consents) {
        checked(actor, principal, invitation, consents);
    }

    private List<MemberInvitationMapper.Snapshot> checked(
            EntryActor actor,
            UUID principal,
            EntryMapper.Invitation invitation,
            List<Consent> consents) {
        transaction();
        var profile = entry.profile(principal);
        var identity = entry.findPrincipal(actor.issuer(), actor.subject());
        var seal = mapper.seal(invitation.id());
        if (profile == null
                || !profile.member()
                || profile.suspended()
                || identity == null
                || !identity.id().equals(principal)
                || identity.terminal()
                || entry.redemption(invitation.id(), principal) == null
                || !invitation.kind().equals("MEMBER_INVITATION")
                || seal == null
                || !seal.issuerPrincipalId().equals(invitation.issuerId())) unavailable();
        var rows = rows(invitation.id());
        validateConsents(rows, consents);
        for (var snapshot : rows) {
            var consent = consent(consents, snapshot.serverId());
            checkConsent(snapshot, consent, false);
            bans.requireNotBanned(principal, snapshot.serverId());
            if (applications.pending(principal, snapshot.serverId()) != null)
                throw new ApiException(ApiErrorCode.APPLICATION_ALREADY_PENDING);
        }
        return rows;
    }

    @Override
    public List<UUID> apply(
            EntryActor actor,
            UUID principal,
            EntryMapper.Invitation invitation,
            List<Consent> consents,
            String requestId) {
        var rows = checked(actor, principal, invitation, consents);
        var ids = new ArrayList<UUID>();
        for (var snapshot : rows) {
            var consent = consent(consents, snapshot.serverId());
            var acceptance = acceptances.find(principal, snapshot.serverId(), consent.rulesId());
            if (acceptance == null) {
                Instant time = now();
                UUID event = BusinessIds.at(time);
                acceptance =
                        new RuleAcceptanceMapper.Row(
                                event,
                                principal,
                                snapshot.serverId(),
                                consent.rulesId(),
                                number(consent.rulesVersion(), true),
                                time,
                                "SELF_CONFIRMED");
                require(acceptances.insert(acceptance));
                require(
                        entry.audit(
                                new PlatformJournal.Audit(
                                        event,
                                        actor.issuer(),
                                        actor.subject(),
                                        "SERVER_RULES_ACCEPTED",
                                        snapshot.serverId(),
                                        "SUCCEEDED",
                                        "INVITATION_RULES_CONFIRMED",
                                        null,
                                        null,
                                        requestId,
                                        time,
                                        time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
                require(entry.publish(event, principal, "SERVER_RULES_ACCEPTED", time));
            }
            Instant time = now();
            UUID id = BusinessIds.at(time);
            var entitlement =
                    new WhitelistReviewMapper.Entitlement(
                            id,
                            principal,
                            snapshot.serverId(),
                            null,
                            "MEMBER_INVITATION",
                            "MEMBER",
                            time,
                            snapshot.expiresAt(),
                            "ACTIVE",
                            0,
                            null);
            require(entitlements.insertEntitlement(entitlement));
            require(
                    mapper.insertSource(
                            new MemberInvitationMapper.Source(
                                    id,
                                    invitation.id(),
                                    principal,
                                    snapshot.serverId(),
                                    acceptance.id(),
                                    acceptance.rulesId(),
                                    acceptance.rulesVersion(),
                                    time)));
            lifecycle.record(entitlement, "CREATED", actor, requestId);
            ids.add(id);
        }
        recheck(invitation.id(), principal, consents);
        return List.copyOf(ids);
    }

    @Override
    public void recheck(UUID invitation, UUID principal, List<Consent> consents) {
        transaction();
        var rows = rows(invitation);
        validateConsents(rows, consents);
        for (var snapshot : rows) {
            checkConsent(snapshot, consent(consents, snapshot.serverId()), true);
            bans.requireNotBanned(principal, snapshot.serverId());
        }
    }

    private void checkConsent(
            MemberInvitationMapper.Snapshot snapshot, Consent consent, boolean applied) {
        var server = usable(snapshot.serverId(), snapshot.expiresAt());
        long revision = number(consent.serverRevision(), false);
        if (revision == Long.MAX_VALUE) unavailable();
        if (server.revision() != revision + (applied ? 1 : 0))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        if (!server.rulesId().equals(consent.rulesId())
                || server.rulesVersion() != number(consent.rulesVersion(), true))
            throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
    }

    private ServerMapper.Row usable(UUID server, Instant expires) {
        var row = servers.share(server);
        if (row == null
                || !row.state().equals("ACTIVE")
                || row.rulesId() == null
                || (expires != null && !now().isBefore(expires)))
            throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        return row;
    }

    private List<MemberInvitationMapper.Snapshot> rows(UUID invitation) {
        var rows = mapper.snapshots(invitation);
        var seal = mapper.seal(invitation);
        if (rows.isEmpty() || rows.size() > 10 || seal == null || seal.serverCount() != rows.size())
            unavailable();
        return rows;
    }

    private static void validateConsents(
            List<MemberInvitationMapper.Snapshot> rows, List<Consent> consents) {
        if (consents == null
                || consents.size() != rows.size()
                || consents.stream()
                        .anyMatch(c -> c == null || c.serverId() == null || c.rulesId() == null)
                || consents.stream().map(Consent::serverId).distinct().count() != rows.size()
                || !new HashSet<>(consents.stream().map(Consent::serverId).toList())
                        .equals(
                                new HashSet<>(
                                        rows.stream()
                                                .map(MemberInvitationMapper.Snapshot::serverId)
                                                .toList())))
            throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
    }

    private static Consent consent(List<Consent> consents, UUID id) {
        return consents.stream()
                .filter(c -> c.serverId().equals(id))
                .findFirst()
                .orElseThrow(
                        () -> new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED));
    }

    @Override
    public List<SealedServer> sealedServers(UUID invitation) {
        transaction();
        return rows(invitation).stream()
                .map(row -> new SealedServer(row.serverId(), row.expiresAt()))
                .toList();
    }

    @Override
    public List<Consent> currentConsents(UUID invitation) {
        transaction();
        return rows(invitation).stream()
                .map(
                        snapshot -> {
                            var server = usable(snapshot.serverId(), snapshot.expiresAt());
                            return new Consent(
                                    server.id(),
                                    server.rulesId(),
                                    Long.toString(server.rulesVersion()),
                                    Long.toString(server.revision()));
                        })
                .toList();
    }

    @Override
    public List<UUID> granted(UUID invitation, UUID principal) {
        transaction();
        return mapper.granted(invitation, principal);
    }

    private static long number(String value, boolean positive) {
        if (value == null || !value.matches(positive ? "[1-9][0-9]{0,18}" : "0|[1-9][0-9]{0,18}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) unavailable();
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
