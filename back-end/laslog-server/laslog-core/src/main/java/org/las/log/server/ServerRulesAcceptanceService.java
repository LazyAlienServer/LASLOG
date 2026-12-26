package org.las.log.server;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class ServerRulesAcceptanceService {
    public record Item(UUID serverId, String name, String revision) {}

    public record Available(boolean qualificationOwnerAvailable, List<Item> items) {}

    public record SearchHit(UUID serverId, String name, String summary, int rank) {}

    public record SearchAvailable(boolean qualificationOwnerAvailable, List<SearchHit> items) {}

    public record Acceptance(
            UUID serverId, UUID rulesId, String rulesVersion, Instant acceptedAt) {}

    public record Preview(
            UUID serverId,
            String name,
            String summary,
            String state,
            String intake,
            String revision,
            String rulesVersion,
            String rules,
            List<ServerLink> links) {}

    public record Presentation(
            UUID serverId,
            String name,
            String summary,
            String intake,
            List<ServerLink> links,
            String connectionAddress,
            List<ServerPresentation.Field> displayFields) {}

    private final ServerMapper servers;
    private final RuleAcceptanceMapper acceptances;
    private final ServerParticipationPolicy policy;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final Clock clock;
    private final TransactionTemplate auditTx;

    public ServerRulesAcceptanceService(
            ServerMapper servers,
            RuleAcceptanceMapper acceptances,
            ServerParticipationPolicy policy,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.servers = servers;
        this.acceptances = acceptances;
        this.policy = policy;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.clock = clock;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Available available(EntryActor actor) {
        return directory(
                actor,
                (owner, principal, rows) ->
                        new Available(
                                owner,
                                rows.stream()
                                        .map(
                                                row ->
                                                        new Item(
                                                                row.id(),
                                                                row.name(),
                                                                Long.toString(row.revision())))
                                        .toList()));
    }

    public SearchAvailable search(EntryActor actor, SearchTerms query, int limit) {
        SearchTerms.requireLimit(limit);
        return safe(
                () ->
                        browser(
                                actor,
                                false,
                                subject -> {
                                    boolean owner = policy.qualificationOwnerAvailable();
                                    if (!subject.member() && !owner)
                                        return new SearchAvailable(false, List.of());
                                    try {
                                        var rows =
                                                servers.searchParticipants(
                                                        subject.id(),
                                                        subject.member(),
                                                        now(),
                                                        query,
                                                        limit);
                                        if (!rows.isEmpty()) {
                                            var ids =
                                                    rows.stream()
                                                            .map(ServerMapper.SearchRow::serverId)
                                                            .toList();
                                            if (servers.shareActiveIds(ids).size() != ids.size()
                                                    || !rows.equals(
                                                            servers.searchParticipants(
                                                                    subject.id(),
                                                                    subject.member(),
                                                                    now(),
                                                                    query,
                                                                    limit)))
                                                throw new ApiException(
                                                        ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                                        }
                                        Instant done = now();
                                        if (rows.stream()
                                                .anyMatch(
                                                        r ->
                                                                r.supportUntil() != null
                                                                        && !done.isBefore(
                                                                                r.supportUntil())))
                                            throw new ApiException(
                                                    ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                                        return new SearchAvailable(
                                                true,
                                                rows.stream()
                                                        .map(
                                                                r ->
                                                                        new SearchHit(
                                                                                r.serverId(),
                                                                                r.name(),
                                                                                r.summary(),
                                                                                r.rank()))
                                                        .toList());
                                    } catch (
                                            org.springframework.dao.QueryTimeoutException failure) {
                                        throw new ApiException(
                                                ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                                    }
                                }));
    }

    public OwnServerAccess access(EntryActor actor) {
        return directory(
                actor,
                (owner, principal, rows) ->
                        OwnServerAccess.read(owner, principal, rows, acceptances, clock));
    }

    @FunctionalInterface
    private interface DirectoryRead<T> {
        T read(boolean owner, UUID principal, List<ServerMapper.Row> servers);
    }

    private <T> T directory(EntryActor actor, DirectoryRead<T> query) {
        return safe(
                () ->
                        browser(
                                actor,
                                false,
                                subject -> {
                                    boolean owner = policy.qualificationOwnerAvailable();
                                    if (!subject.member() && !owner)
                                        return query.read(false, subject.id(), List.of());
                                    var rows = acceptances.activeServers();
                                    if (rows.size() > 100) unavailable();
                                    if (subject.member())
                                        return query.read(
                                                owner,
                                                subject.id(),
                                                policy.memberDirectory(subject, rows));
                                    var proofs = new ArrayList<ServerParticipationPolicy.Proof>();
                                    for (var row : rows) {
                                        var proof = policy.resolve(subject, row.id());
                                        if (proof != null) proofs.add(proof);
                                    }
                                    var result =
                                            query.read(
                                                    owner,
                                                    subject.id(),
                                                    proofs.stream()
                                                            .map(
                                                                    ServerParticipationPolicy.Proof
                                                                            ::server)
                                                            .toList());
                                    for (var proof : proofs) policy.recheck(subject, proof);
                                    return result;
                                }));
    }

    public Preview preview(EntryActor actor, UUID server) {
        return safe(
                () ->
                        browser(
                                actor,
                                false,
                                subject -> {
                                    var proof = policy.require(subject, server);
                                    var result = view(proof.server());
                                    policy.recheck(subject, proof);
                                    return result;
                                }));
    }

    public Presentation presentation(EntryActor actor, UUID server, String defaultAddress) {
        return safe(
                () ->
                        browser(
                                actor,
                                false,
                                subject -> {
                                    var proof = policy.require(subject, server);
                                    var row = proof.server();
                                    var settings =
                                            ServerPresentation.from(servers.presentation(server));
                                    var result =
                                            new Presentation(
                                                    row.id(),
                                                    row.name(),
                                                    row.summary(),
                                                    row.intake(),
                                                    List.copyOf(servers.links(server)),
                                                    settings.connectionAddressOverride() == null
                                                            ? defaultAddress
                                                            : settings.connectionAddressOverride(),
                                                    settings.displayFields());
                                    policy.recheck(subject, proof);
                                    return result;
                                }));
    }

    public Acceptance own(EntryActor actor, UUID server) {
        return safe(
                () ->
                        browser(
                                actor,
                                false,
                                subject -> {
                                    var proof = policy.require(subject, server);
                                    var result = current(subject.id(), proof.server());
                                    policy.recheck(subject, proof);
                                    return result;
                                }));
    }

    public Acceptance accept(
            EntryActor actor,
            UUID server,
            UUID rulesId,
            String rulesVersion,
            boolean confirmed,
            String expected,
            String requestId) {
        try {
            if (!confirmed
                    || rulesId == null
                    || rulesVersion == null
                    || !rulesVersion.matches("[1-9][0-9]{0,18}")) invalid();
            long version;
            try {
                version = Long.parseLong(rulesVersion);
            } catch (NumberFormatException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
            return browser(
                    actor,
                    true,
                    subject -> {
                        var proof = policy.require(subject, server);
                        var row = proof.server();
                        new ResourceVersion(row.revision()).requireIfMatch(expected);
                        if (!rulesId.equals(row.rulesId()) || version != row.rulesVersion())
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        var rules = servers.rules(rulesId);
                        if (rules == null
                                || !rules.serverId().equals(server)
                                || rules.version() != version) unavailable();
                        var original = acceptances.find(subject.id(), server, rulesId);
                        if (original != null) {
                            policy.recheck(subject, proof);
                            return status(row, original);
                        }
                        Instant time = now();
                        UUID event = BusinessIds.at(time);
                        require(
                                acceptances.insert(
                                        new RuleAcceptanceMapper.Row(
                                                event,
                                                subject.id(),
                                                server,
                                                rulesId,
                                                version,
                                                time,
                                                "SELF_CONFIRMED")));
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                "SERVER_RULES_ACCEPTED",
                                                server,
                                                "SUCCEEDED",
                                                "CURRENT_RULES_CONFIRMED",
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.atOffset(ZoneOffset.UTC)
                                                        .plusYears(2)
                                                        .toInstant())));
                        require(entry.publish(event, subject.id(), "SERVER_RULES_ACCEPTED", time));
                        var stored = acceptances.find(subject.id(), server, rulesId);
                        if (stored == null) unavailable();
                        var result = status(row, stored);
                        policy.recheck(subject, proof);
                        return result;
                    });
        } catch (ApiException denied) {
            failure(actor, server, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, server, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (SecurityStateException expired) {
            failure(actor, server, requestId, "DENIED", "SESSION_EXPIRED");
            throw expired;
        } catch (RuntimeException unavailable) {
            failure(actor, server, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private <T> T browser(EntryActor actor, boolean write, Function<Facts, T> operation) {
        return loginAuthority.ordinary(
                actor,
                () -> {
                    if (!(write ? entry.exclusiveGate() : entry.shareGate())) unavailable();
                    var subject = facts.own(actor.issuer(), actor.subject());
                    caller(subject);
                    facts.shareProfiles(List.of(subject.id()));
                    subject = facts.ownWithReadiness(actor.issuer(), actor.subject());
                    caller(subject);
                    org.las.log.authorization.PeopleAdmission.requireCaller(
                            Boolean.TRUE.equals(subject.ready()));
                    return operation.apply(subject);
                });
    }

    private Acceptance current(UUID principal, ServerMapper.Row server) {
        return status(
                server,
                server.rulesId() == null
                        ? null
                        : acceptances.find(principal, server.id(), server.rulesId()));
    }

    private static Acceptance status(ServerMapper.Row server, RuleAcceptanceMapper.Row row) {
        if (row != null
                && (!row.serverId().equals(server.id())
                        || !row.rulesId().equals(server.rulesId())
                        || row.rulesVersion() != server.rulesVersion())) unavailable();
        return new Acceptance(
                server.id(),
                server.rulesId(),
                Long.toString(server.rulesVersion()),
                row == null ? null : row.acceptedAt());
    }

    private Preview view(ServerMapper.Row row) {
        var rules = row.rulesId() == null ? null : servers.rules(row.rulesId());
        if (rules != null
                && (!rules.serverId().equals(row.id()) || rules.version() != row.rulesVersion()))
            unavailable();
        return new Preview(
                row.id(),
                row.name(),
                row.summary(),
                row.state(),
                row.intake(),
                Long.toString(row.revision()),
                Long.toString(row.rulesVersion()),
                rules == null ? null : rules.body(),
                List.copyOf(servers.links(row.id())));
    }

    private static void caller(Facts subject) {
        if (subject == null || !subject.entered())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (subject.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (subject.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private void failure(
            EntryActor actor, UUID server, String requestId, String outcome, String reason) {
        try {
            auditTx.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                "SERVER_RULE_ACCEPTANCE_ATTEMPT",
                                                server,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static <T> T safe(java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException | SsoStateUnavailableException | SecurityStateException expected) {
            throw expected;
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private static void require(int rows) {
        if (rows != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
