package org.las.log.server;

import static org.las.log.server.WhitelistAccess.safe;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.WhitelistAccess.Context;
import org.las.log.server.WhitelistAccess.Mode;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;

/** Independent member/visitor sources and exact terminal governance; never a game-admission API. */
public final class EntitlementGovernanceService {
    public record Item(
            UUID entitlementId,
            String source,
            String state,
            String revision,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt) {}

    public record Target(
            UUID principalId,
            boolean member,
            boolean suspended,
            boolean terminal,
            String serverRevision,
            UUID pendingApplicationId,
            List<Item> entitlements,
            boolean visitorQualified,
            WhitelistSupportService.Support support,
            ServerMapper.Person person) {}

    public record Grant(
            UUID grantorPrincipalId, String reason, boolean selfGrant, Instant grantedAt) {
        @Override
        public String toString() {
            return "GrantAttribution[REDACTED]";
        }
    }

    public record Ending(
            UUID actorPrincipalId,
            String action,
            String reason,
            Instant endedAt,
            String emailStatus) {
        @Override
        public String toString() {
            return "EndingAttribution[REDACTED]";
        }
    }

    public record Invitation(
            UUID invitationId,
            UUID issuerPrincipalId,
            String reason,
            UUID rulesId,
            String rulesVersion,
            Instant grantedAt) {
        @Override
        public String toString() {
            return "InvitationAttribution[REDACTED]";
        }
    }

    public record Detail(
            UUID entitlementId,
            UUID serverId,
            UUID principalId,
            UUID applicationId,
            String source,
            String state,
            String revision,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            Grant grant,
            Ending ending,
            String eligibility,
            Invitation invitation,
            List<String> expiredTextFields) {
        @Override
        public String toString() {
            return "EntitlementDetail[REDACTED]";
        }
    }

    public record Granted(UUID entitlementId, boolean repeated) {}

    public record Extension(
            UUID extensionId,
            String revision,
            UUID actorPrincipalId,
            Instant previousExpiresAt,
            Instant expiresAt,
            String reason,
            Instant extendedAt,
            boolean reasonExpired) {
        @Override
        public String toString() {
            return "Extension[REDACTED]";
        }
    }

    public record Cooldown(
            UUID principalId,
            UUID serverId,
            String serverRevision,
            Instant cooldownUntil,
            String impactDigest,
            List<EntitlementGovernanceMapper.CooldownSource> sources) {}

    public record CooldownEnded(UUID overrideId, int endedSources) {}

    public record ExecutionStatus(String state, String pendingCommands, String appliedCommands) {}

    public record Ended(Detail detail, ExecutionStatus execution) {}

    private final EntitlementGovernanceMapper mapper;
    private final WhitelistReviewMapper entitlements;
    private final WhitelistApplicationMapper applications;
    private final ServerMapper servers;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final ServerAuthority authority;
    private final EntryMapper entry;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final PasswordEvidenceCustody passwords;
    private final String issuer;
    private final Clock clock;
    private final WhitelistMutationAudit audit;
    private final WhitelistAccess browser;
    private final BanPolicy bans;
    private final ServerParticipationPolicy participation;
    private final WhitelistSupportService supports;
    private final MemberInvitationMapper invitations;
    private final org.las.log.platform.retention.BusinessTextProjection text;
    private static final String GRANT = "server.whitelist_entitlement.grant",
            REMOVE = "server.whitelist_entitlement.remove",
            EXTEND = "server.whitelist_entitlement.extend",
            COOLDOWN = "server.whitelist_cooldown.end";

    public EntitlementGovernanceService(
            EntitlementGovernanceMapper mapper,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            ServerAuthority authority,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions,
            BanPolicy bans,
            ServerParticipationPolicy participation,
            WhitelistSupportService supports,
            MemberInvitationMapper invitations) {
        this.mapper = mapper;
        this.entitlements = entitlements;
        this.applications = applications;
        this.servers = servers;
        this.lifecycle = lifecycle;
        this.authority = authority;
        this.entry = entry;
        this.facts = facts;
        this.access = access;
        this.passwords = passwords;
        this.issuer = issuer;
        this.clock = clock;
        this.bans = Objects.requireNonNull(bans);
        this.participation = Objects.requireNonNull(participation);
        this.supports = Objects.requireNonNull(supports);
        this.invitations = Objects.requireNonNull(invitations);
        this.text = new org.las.log.platform.retention.BusinessTextProjection(mapper, clock);
        browser = new WhitelistAccess(entry, facts, sessions, access, issuer, text);
        audit =
                new WhitelistMutationAudit(
                        "ENTITLEMENT_GOVERNANCE_ATTEMPT", entry, clock, transactions);
    }

    public Target target(EntryActor actor, UUID server, UUID principal) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = management(context, server, GRANT);
                                    var target = known(principal);
                                    var pending = applications.pending(principal, server);
                                    var rows =
                                            entitlements.own(principal, server).stream()
                                                    .map(
                                                            row ->
                                                                    new Item(
                                                                            row.id(),
                                                                            row.source(),
                                                                            row.state(),
                                                                            Long.toString(
                                                                                    row.revision()),
                                                                            row.createdAt(),
                                                                            row.expiresAt(),
                                                                            row.endedAt()))
                                                    .toList();
                                    boolean qualified =
                                            participation.visitorQualified(target, server);
                                    var support = supports.snapshot(principal, server);
                                    var result =
                                            new Target(
                                                    target.id(),
                                                    target.member(),
                                                    target.suspended(),
                                                    target.terminal(),
                                                    proof.dependencies().getFirst().revision(),
                                                    pending == null ? null : pending.id(),
                                                    rows,
                                                    qualified,
                                                    support,
                                                    servers.people(List.of(principal)).getFirst());
                                    authority.recheck(
                                            context.caller(), request(server, GRANT), proof);
                                    supports.recheck(support);
                                    if (qualified
                                            && !participation.visitorQualified(target, server))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    return result;
                                }));
    }

    public WhitelistSupportService.Support ownSupport(EntryActor actor, UUID server) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    if (servers.share(server) == null)
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var support = supports.snapshot(context.caller().id(), server);
                                    supports.recheck(support);
                                    return support;
                                }));
    }

    public Detail detail(EntryActor actor, UUID server, UUID id) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = management(context, server, REMOVE);
                                    var result = view(existing(server, id, false));
                                    authority.recheck(
                                            context.caller(), request(server, REMOVE), proof);
                                    return result;
                                }));
    }

    public Detail own(EntryActor actor, UUID server, UUID id) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READ,
                                null,
                                context -> {
                                    var row = existing(server, id, false);
                                    if (!row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    return view(row);
                                }));
    }

    public List<Extension> extensions(EntryActor actor, UUID server, UUID id, boolean own) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    DomainAuthority.Proof proof = null;
                                    if (!own) proof = management(context, server, EXTEND);
                                    var row = existing(server, id, false);
                                    if (own && !row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var result =
                                            mapper.extensions(id).stream()
                                                    .map(
                                                            e -> {
                                                                boolean expired =
                                                                        text.fields(
                                                                                        "EXTENSION",
                                                                                        e
                                                                                                .extensionId())
                                                                                .contains("reason");
                                                                return new Extension(
                                                                        e.extensionId(),
                                                                        Long.toString(e.revision()),
                                                                        e.actorPrincipalId(),
                                                                        e.previousExpiresAt(),
                                                                        e.expiresAt(),
                                                                        expired ? null : e.reason(),
                                                                        e.extendedAt(),
                                                                        expired);
                                                            })
                                                    .toList();
                                    if (!own)
                                        authority.recheck(
                                                context.caller(), request(server, EXTEND), proof);
                                    return result;
                                }));
    }

    public Detail extend(
            EntryActor actor,
            UUID server,
            UUID id,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    String normalized = reason(reason, confirmed);
                    Instant deadline = precision(expires);
                    var initial =
                            browser.qualified(
                                    actor,
                                    Mode.READY_READ,
                                    null,
                                    context -> {
                                        management(context, server, EXTEND);
                                        return existing(server, id, false);
                                    });
                    var target = known(initial.principalId());
                    var observed = access.current(target.subject());
                    return browser.qualified(
                            actor,
                            Mode.READY_WRITE,
                            observed,
                            context -> {
                                management(context, server, EXTEND);
                                facts.shareProfiles(List.of(target.id()));
                                var current = known(target.id(), true);
                                if (!current.issuer().equals(target.issuer())
                                        || !current.subject().equals(target.subject())
                                        || current.suspended()
                                        || current.terminal()
                                        || observed.state().decision()
                                                != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var eligibility =
                                        participation.requireEligibility(
                                                current, server, initial.eligibility());
                                var row = existing(server, id, true);
                                bans.requireNotBanned(row.principalId(), server);
                                version(row, expected);
                                active(row);
                                if (row.expiresAt() == null
                                        || (deadline != null && !deadline.isAfter(row.expiresAt())))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        Boolean.TRUE.equals(current.ready()));
                                if (row.revision() == Long.MAX_VALUE) unavailable();
                                Instant time = now();
                                require(mapper.extend(id, deadline));
                                require(
                                        mapper.insertExtension(
                                                new EntitlementGovernanceMapper.Extension(
                                                        BusinessIds.at(time),
                                                        id,
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        row.expiresAt(),
                                                        deadline,
                                                        row.revision() + 1,
                                                        normalized,
                                                        time)));
                                lifecycle.record(row, "EXTENDED", actor, requestId);
                                var result = view(entitlements.entitlement(id));
                                management(context, server, EXTEND);
                                participation.recheckEligibility(current, eligibility);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public Cooldown cooldown(EntryActor actor, UUID server, UUID principal) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = management(context, server, COOLDOWN);
                                    known(principal);
                                    var result =
                                            cooldownSnapshot(
                                                    principal,
                                                    server,
                                                    proof.dependencies().getFirst().revision());
                                    authority.recheck(
                                            context.caller(), request(server, COOLDOWN), proof);
                                    recheckSources(result);
                                    return result;
                                }));
    }

    public CooldownEnded endCooldown(
            EntryActor actor,
            UUID server,
            UUID principal,
            String reason,
            boolean confirmed,
            String expected,
            String digest,
            String requestId) {
        return audit.attempt(
                actor,
                principal,
                requestId,
                () -> {
                    String normalized = reason(reason, confirmed);
                    if (digest == null || !digest.matches("[0-9a-f]{64}")) invalid();
                    return browser.recent(
                            actor,
                            passwords,
                            context -> {
                                var proof = management(context, server, COOLDOWN);
                                known(principal);
                                new ResourceVersion(
                                                Long.parseLong(
                                                        proof.dependencies().getFirst().revision()))
                                        .requireIfMatch(expected);
                                var checked =
                                        cooldownSnapshot(
                                                principal,
                                                server,
                                                proof.dependencies().getFirst().revision());
                                if (checked.sources().isEmpty()
                                        || !java.security.MessageDigest.isEqual(
                                                digest.getBytes(
                                                        java.nio.charset.StandardCharsets.US_ASCII),
                                                checked.impactDigest()
                                                        .getBytes(
                                                                java.nio.charset.StandardCharsets
                                                                        .US_ASCII)))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                Instant time = now();
                                UUID event = BusinessIds.at(time);
                                require(
                                        mapper.insertOverride(
                                                event,
                                                principal,
                                                server,
                                                context.caller().id(),
                                                digest,
                                                normalized,
                                                time));
                                for (var source : checked.sources())
                                    require(
                                            mapper.insertOverrideSource(
                                                    event, principal, server, source));
                                require(entitlements.advanceGate());
                                require(servers.advance(server, time));
                                require(
                                        entry.audit(
                                                new PlatformJournal.Audit(
                                                        event,
                                                        actor.issuer(),
                                                        actor.subject(),
                                                        "WHITELIST_COOLDOWN_ENDED",
                                                        principal,
                                                        "SUCCEEDED",
                                                        "EXACT_SOURCES",
                                                        null,
                                                        null,
                                                        requestId,
                                                        time,
                                                        time.atOffset(ZoneOffset.UTC)
                                                                .plusYears(2)
                                                                .toInstant())));
                                require(
                                        entry.publish(
                                                event,
                                                principal,
                                                "WHITELIST_COOLDOWN_ENDED",
                                                time));
                                if (!principal.equals(context.caller().id()))
                                    require(
                                            entry.publish(
                                                    event,
                                                    context.caller().id(),
                                                    "WHITELIST_COOLDOWN_ENDED",
                                                    time));
                                management(context, server, COOLDOWN);
                                recheckSources(checked);
                                return new CooldownEnded(event, checked.sources().size());
                            });
                });
    }

    private Cooldown cooldownSnapshot(UUID principal, UUID server, String revision) {
        var sources = mapper.cooldownSources(principal, server, now());
        if (sources.size() > 100) unavailable();
        Instant until =
                sources.stream()
                        .map(EntitlementGovernanceMapper.CooldownSource::cooldownUntil)
                        .max(Comparator.naturalOrder())
                        .orElse(null);
        return new Cooldown(
                principal,
                server,
                revision,
                until,
                digest(principal + ":" + server + ":" + sources),
                List.copyOf(sources));
    }

    private void recheckSources(Cooldown checked) {
        if (checked.sources().stream()
                .anyMatch(
                        source ->
                                now().isBefore(source.endedAt())
                                        || !now().isBefore(source.cooldownUntil())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public Granted grant(
            EntryActor actor,
            UUID server,
            UUID principal,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return audit.attempt(
                actor,
                server,
                requestId,
                () -> {
                    String normalized = reason(reason, confirmed);
                    if (principal == null || key == null || !key.matches("[A-Za-z0-9._:-]{8,128}"))
                        invalid();
                    Instant deadline = precision(expires);
                    browser.qualified(
                            actor,
                            Mode.READY_READ,
                            null,
                            context -> {
                                management(context, server, GRANT);
                                return null;
                            });
                    var target = known(principal);
                    var observed = access.current(target.subject());
                    return browser.qualified(
                            actor,
                            Mode.READY_WRITE,
                            observed,
                            context -> {
                                management(context, server, GRANT);
                                facts.shareProfiles(List.of(principal));
                                var current = known(principal);
                                bans.requireNotBanned(principal, server);
                                if (!current.issuer().equals(target.issuer())
                                        || !current.subject().equals(target.subject())
                                        || current.suspended()
                                        || current.terminal()
                                        || observed.state().decision()
                                                != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var eligibility = participation.require(current, server);
                                if (!mapper.lockKey(
                                        context.caller().id() + ":" + server + ":" + key))
                                    unavailable();
                                String fingerprint = fingerprint(principal, deadline, normalized);
                                var receipt = mapper.receipt(context.caller().id(), server, key);
                                if (receipt != null) {
                                    if (!now().isBefore(receipt.expiresAt())
                                            || !Objects.equals(receipt.fingerprint(), fingerprint))
                                        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                                    var row = existing(server, receipt.entitlementId(), false);
                                    if (!row.principalId().equals(principal)
                                            || !row.source().equals("DIRECT_GRANT")) unavailable();
                                    management(context, server, GRANT);
                                    participation.recheckEligibility(
                                            current,
                                            participation.requireEligibility(
                                                    current, server, row.eligibility()));
                                    return new Granted(row.id(), true);
                                }
                                var resource = servers.share(server);
                                new ResourceVersion(resource.revision()).requireIfMatch(expected);
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        Boolean.TRUE.equals(known(principal, true).ready()));
                                if (applications.pending(principal, server) != null)
                                    throw new ApiException(
                                            ApiErrorCode.APPLICATION_ALREADY_PENDING);
                                lifecycle.expireScope(principal, server);
                                Instant time = now();
                                if (deadline != null && !time.isBefore(deadline)) invalid();
                                UUID id = BusinessIds.at(time);
                                var row =
                                        new WhitelistReviewMapper.Entitlement(
                                                id,
                                                principal,
                                                server,
                                                null,
                                                "DIRECT_GRANT",
                                                eligibility.visitor() == null
                                                        ? "MEMBER"
                                                        : "VISITOR",
                                                time,
                                                deadline,
                                                "ACTIVE",
                                                0,
                                                null);
                                require(entitlements.insertEntitlement(row));
                                require(
                                        mapper.insertGrant(
                                                new EntitlementGovernanceMapper.Grant(
                                                        id,
                                                        principal,
                                                        server,
                                                        context.caller().id(),
                                                        normalized,
                                                        principal.equals(context.caller().id()),
                                                        time)));
                                require(
                                        mapper.insertReceipt(
                                                context.caller().id(),
                                                server,
                                                key,
                                                fingerprint,
                                                id,
                                                time,
                                                time.plusSeconds(86400)));
                                lifecycle.record(row, "CREATED", actor, requestId);
                                management(context, server, GRANT);
                                participation.recheckEligibility(current, eligibility);
                                if (deadline != null && !now().isBefore(deadline))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                return new Granted(id, false);
                            });
                });
    }

    public Detail remove(
            EntryActor actor,
            UUID server,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return removeOutcome(actor, server, id, reason, confirmed, expected, requestId).detail();
    }

    public Ended removeOutcome(
            EntryActor actor,
            UUID server,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    String normalized = reason(reason, confirmed);
                    return browser.recent(
                            actor,
                            passwords,
                            context -> {
                                management(context, server, REMOVE);
                                var row = existing(server, id, true);
                                version(row, expected);
                                if (row.state().equals("ACTIVE")
                                        && row.eligibility().equals("VISITOR")) {
                                    participation.reconcileVisitor(row.principalId(), server);
                                    row = entitlements.entitlement(id);
                                    if (!row.state().equals("ACTIVE")) {
                                        var result = ended(row);
                                        management(context, server, REMOVE);
                                        return result;
                                    }
                                }
                                if (row.state().equals("ADMINISTRATIVE_REMOVAL")) {
                                    var result = ended(row);
                                    management(context, server, REMOVE);
                                    return result;
                                }
                                requireOpen(row);
                                Instant time = now();
                                require(
                                        mapper.insertEnding(
                                                new EntitlementGovernanceMapper.Ending(
                                                        row.id(),
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        "ADMINISTRATIVE_REMOVAL",
                                                        normalized,
                                                        time,
                                                        "CHANNEL_UNAVAILABLE")));
                                lifecycle.endBy(
                                        row, "ADMINISTRATIVE_REMOVAL", actor, requestId, time);
                                var result = ended(entitlements.entitlement(id));
                                management(context, server, REMOVE);
                                if (row.eligibility().equals("VISITOR"))
                                    participation.requireVisitorSupport(row.principalId(), server);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public Detail surrender(
            EntryActor actor,
            UUID server,
            UUID id,
            boolean confirmed,
            String expected,
            String requestId) {
        return surrenderOutcome(actor, server, id, confirmed, expected, requestId).detail();
    }

    public Ended surrenderOutcome(
            EntryActor actor,
            UUID server,
            UUID id,
            boolean confirmed,
            String expected,
            String requestId) {
        return audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    if (!confirmed) invalid();
                    return browser.qualified(
                            actor,
                            Mode.WRITE,
                            null,
                            context -> {
                                var row = existing(server, id, true);
                                if (!row.principalId().equals(context.caller().id()))
                                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                var resource = servers.share(server);
                                if (resource == null || !resource.state().equals("ACTIVE"))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                version(row, expected);
                                if (row.state().equals("ACTIVE")
                                        && row.eligibility().equals("VISITOR")) {
                                    participation.reconcileVisitor(row.principalId(), server);
                                    row = entitlements.entitlement(id);
                                    if (!row.state().equals("ACTIVE")) return ended(row);
                                }
                                if (row.state().equals("VOLUNTARY_SURRENDER")) return ended(row);
                                requireOpen(row);
                                var eligibility =
                                        row.eligibility().equals("VISITOR")
                                                ? participation.requireEligibility(
                                                        context.caller(), server, "VISITOR")
                                                : null;
                                Instant time = now();
                                require(
                                        mapper.insertEnding(
                                                new EntitlementGovernanceMapper.Ending(
                                                        row.id(),
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        "VOLUNTARY_SURRENDER",
                                                        null,
                                                        time,
                                                        null)));
                                lifecycle.endBy(row, "VOLUNTARY_SURRENDER", actor, requestId, time);
                                var result = ended(entitlements.entitlement(id));
                                if (eligibility != null)
                                    participation.recheckEligibility(context.caller(), eligibility);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public ExecutionStatus executionStatus(EntryActor actor, UUID server, UUID id, boolean own) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                own ? Mode.READ : Mode.READY_READ,
                                null,
                                context -> {
                                    DomainAuthority.Proof proof = null;
                                    if (!own) proof = management(context, server, REMOVE);
                                    var row = existing(server, id, false);
                                    if (own && !row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var result = executionStatus(id);
                                    if (!own)
                                        authority.recheck(
                                                context.caller(), request(server, REMOVE), proof);
                                    return result;
                                }));
    }

    private Ended ended(WhitelistReviewMapper.Entitlement row) {
        return new Ended(view(row), executionStatus(row.id()));
    }

    private ExecutionStatus executionStatus(UUID id) {
        var counts = mapper.executionCounts(id);
        if (counts == null) unavailable();
        return new ExecutionStatus(
                counts.pending() > 0
                        ? "ENFORCEMENT_PENDING"
                        : counts.applied() > 0 ? "APPLIED" : "NOT_REQUIRED",
                Long.toString(counts.pending()),
                Long.toString(counts.applied()));
    }

    private DomainAuthority.Proof management(Context context, UUID server, String key) {
        var proof = authority.resolve(context.caller(), request(server, key));
        if (!proof.candidate() || (proof.until() != null && !now().isBefore(proof.until())))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return proof;
    }

    private static AuthorizationRequest request(UUID server, String key) {
        return new AuthorizationRequest(key, "SERVER", server);
    }

    private Facts known(UUID id) {
        return known(id, false);
    }

    private Facts known(UUID id, boolean ordinary) {
        var target =
                id == null ? null : ordinary ? facts.targetWithReadiness(id) : facts.target(id);
        if (target == null || !target.entered() || !issuer.equals(target.issuer()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return target;
    }

    private WhitelistReviewMapper.Entitlement existing(UUID server, UUID id, boolean lock) {
        var row =
                id == null
                        ? null
                        : lock ? entitlements.lockEntitlement(id) : entitlements.entitlement(id);
        if (row == null || !row.serverId().equals(server))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private List<String> expired(WhitelistReviewMapper.Entitlement row) {
        var fields = new ArrayList<>(text.fields("ENTITLEMENT", row.id()));
        if (row.source().equals("MEMBER_INVITATION")) {
            var source = invitations.attribution(row.id());
            if (source == null) unavailable();
            if (text.fields("MEMBER_INVITATION", source.invitationId()).contains("reason"))
                fields.add("invitation.reason");
        }
        return fields.stream().sorted().toList();
    }

    private Detail view(WhitelistReviewMapper.Entitlement row) {
        if (row == null) unavailable();
        var grant = mapper.grant(row.id());
        var ending = mapper.ending(row.id());
        if (row.source().equals("DIRECT_GRANT") && grant == null) unavailable();
        if (Set.of("ADMINISTRATIVE_REMOVAL", "VOLUNTARY_SURRENDER").contains(row.state())
                && ending == null) unavailable();
        var source = invitations.attribution(row.id());
        if (row.source().equals("MEMBER_INVITATION") != (source != null)) unavailable();
        var expired = expired(row);
        return new Detail(
                row.id(),
                row.serverId(),
                row.principalId(),
                row.applicationId(),
                row.source(),
                row.state(),
                Long.toString(row.revision()),
                row.createdAt(),
                row.expiresAt(),
                row.endedAt(),
                grant == null
                        ? null
                        : new Grant(
                                grant.grantorPrincipalId(),
                                expired.contains("grant.reason") ? null : grant.reason(),
                                grant.selfGrant(),
                                grant.grantedAt()),
                ending == null
                        ? null
                        : new Ending(
                                ending.actorPrincipalId(),
                                ending.action(),
                                expired.contains("ending.reason") ? null : ending.reason(),
                                ending.endedAt(),
                                ending.emailStatus()),
                row.eligibility(),
                source == null
                        ? null
                        : new Invitation(
                                source.invitationId(),
                                source.issuerPrincipalId(),
                                expired.contains("invitation.reason") ? null : source.reason(),
                                source.rulesId(),
                                Long.toString(source.rulesVersion()),
                                source.grantedAt()),
                expired);
    }

    private static String reason(String value, boolean confirmed) {
        if (!confirmed || value == null || value.length() > 512) invalid();
        return ServerText.text(value, 512, true, false);
    }

    private void active(WhitelistReviewMapper.Entitlement row) {
        if (now().isBefore(row.createdAt())) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        requireOpen(row);
    }

    private void requireOpen(WhitelistReviewMapper.Entitlement row) {
        if (!row.state().equals("ACTIVE")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        beforeExpiry(row);
    }

    private void beforeExpiry(WhitelistReviewMapper.Entitlement row) {
        if (row.expiresAt() != null && !now().isBefore(row.expiresAt()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private void version(WhitelistReviewMapper.Entitlement row, String expected) {
        TextRepresentation.require(
                expected, row.revision(), expired(row), TextRepresentation.ENTITLEMENT);
    }

    private static String fingerprint(UUID principal, Instant deadline, String reason) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            (principal + ":" + deadline + ":" + reason)
                                                    .getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String digest(String text) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            text.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return precision(clock.instant());
    }

    private static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
