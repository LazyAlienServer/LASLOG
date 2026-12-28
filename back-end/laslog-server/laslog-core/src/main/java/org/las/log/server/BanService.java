package org.las.log.server;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.infrastructure.*;

/** Independent restrictions/appeals;durable game execution is reported separately. */
public final class BanService {
    public record BanDetail(
            UUID banId,
            UUID principalId,
            UUID serverId,
            UUID creatorId,
            String reason,
            Instant createdAt,
            Instant expiresAt,
            String state,
            String revision,
            Instant endedAt,
            UUID endingActorId,
            String endingReason,
            String emailStatus,
            List<String> expiredTextFields) {
        @Override
        public String toString() {
            return "BanDetail[REDACTED]";
        }
    }

    public record AppealDetail(
            UUID appealId,
            UUID banId,
            UUID principalId,
            UUID serverId,
            String statement,
            Instant submittedAt,
            String state,
            String revision,
            Instant endedAt,
            UUID reviewerId,
            String note,
            List<String> expiredTextFields,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                    ServerPerson person) {
        @Override
        public String toString() {
            return "AppealDetail[REDACTED]";
        }
    }

    public record Target(
            UUID principalId,
            UUID serverId,
            String serverRevision,
            boolean selfTarget,
            List<BanDetail> items,
            ServerPerson person) {}

    public record OwnAppeals(BanDetail ban, Instant cooldownUntil, List<AppealDetail> items) {}

    public record Created(UUID id, boolean repeated) {}

    private record Context(EntryActor actor, Facts caller) {}

    private final BanMapper mapper;
    private final GameExecutionQuery executions;
    private final BanLifecycle lifecycle;
    private final BanPolicy policy;
    private final WhitelistApplicationMapper applications;
    private final WhitelistReviewMapper reviews;
    private final ServerMapper servers;
    private final ServerAuthority authority;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final org.springframework.transaction.support.TransactionTemplate auditTx;
    private final org.las.log.platform.retention.BusinessTextProjection text;

    public BanService(
            BanMapper mapper,
            GameExecutionQuery executions,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            BanLifecycle lifecycle,
            BanPolicy policy,
            WhitelistApplicationMapper applications,
            WhitelistReviewMapper reviews,
            ServerMapper servers,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.executions = executions;
        this.lifecycle = lifecycle;
        this.policy = policy;
        this.applications = applications;
        this.reviews = reviews;
        this.servers = servers;
        this.authority = authority;
        this.entry = entry;
        this.facts = facts;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        this.text = new org.las.log.platform.retention.BusinessTextProjection(metadata, clock);
        auditTx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Target target(EntryActor actor, UUID server, UUID principal) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    management(c, server, "server.ban.manage");
                    known(principal);
                    reconcileScope(principal, server);
                    var resource = servers.share(server);
                    var result =
                            new Target(
                                    principal,
                                    server,
                                    Long.toString(resource.revision()),
                                    principal.equals(c.caller().id()),
                                    history(principal, server),
                                    servers.people(List.of(principal)).getFirst());
                    management(c, server, "server.ban.manage");
                    return result;
                });
    }

    public OperationImpact createImpact(EntryActor actor, UUID server, UUID principal) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    management(c, server, "server.ban.manage");
                    known(principal);
                    if (servers.people(List.of(principal)).stream()
                            .noneMatch(p -> !p.kind().equals("DELETED_USER"))) missing();
                    self(c, principal);
                    var row = servers.share(server);
                    var at = now();
                    var existing = mapper.storedActive(principal, server);
                    if (existing != null
                            && (existing.expiresAt() == null || at.isBefore(existing.expiresAt())))
                        conflict();
                    var pending = applications.pending(principal, server);
                    if (pending != null && pending.revision() == Long.MAX_VALUE) unavailable();
                    var inspection = authority.inspect(c.caller(), server);
                    int admitted =
                            inspection.candidate()
                                    ? executions.admittedOnServer(server, principal)
                                    : -1;
                    management(c, server, "server.ban.manage");
                    if (!inspection.equals(authority.inspect(c.caller(), server))) conflict();
                    return new OperationImpact(
                                    "SERVER_BAN",
                                    server,
                                    principal,
                                    List.of(Long.toString(row.revision())),
                                    OperationImpact.deadline(at, inspection.until()),
                                    List.of(
                                            OperationImpact.change("BLOCK_SERVER_ADMISSION"),
                                            OperationImpact.change(
                                                    "REJECT_TARGET_APPLICATION",
                                                    pending == null ? 0 : 1),
                                            OperationImpact.preserved("BAN_RETAINS_ENTITLEMENTS"),
                                            admitted < 0 || admitted > 1000
                                                    ? OperationImpact.unknown(
                                                            "ADMITTED_CONNECTIONS")
                                                    : OperationImpact.change(
                                                            "ADMITTED_CONNECTIONS", admitted),
                                            OperationImpact.unknown("GAME_EXECUTION")))
                            .current(now());
                });
    }

    public List<BanDetail> own(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                false,
                c -> {
                    if (servers.share(server) == null) missing();
                    reconcileScope(c.caller().id(), server);
                    return history(c.caller().id(), server);
                });
    }

    public BanDetail detail(EntryActor actor, UUID server, UUID id) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    management(c, server, "server.ban.manage");
                    var row = ban(server, id);
                    lifecycle.reconcile(row);
                    var result = view(mapper.ban(id));
                    management(c, server, "server.ban.manage");
                    return result;
                });
    }

    public Created create(
            EntryActor actor,
            UUID server,
            UUID principal,
            String reason,
            Instant expiry,
            boolean confirmed,
            String expected,
            String key) {
        return createOutcome(actor, server, principal, reason, expiry, confirmed, expected, key)
                .data();
    }

    public GameExecutionStatus.Outcome<Created> createOutcome(
            EntryActor actor,
            UUID server,
            UUID principal,
            String reason,
            Instant expiry,
            boolean confirmed,
            String expected,
            String key) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    management(c, server, "server.ban.manage");
                    known(principal);
                    self(c, principal);
                    String text = reason(reason, confirmed);
                    key(key);
                    Instant until = precision(expiry);
                    String fingerprint = digest(principal + ":" + text + ":" + until);
                    var receipt = mapper.banReceipt(c.caller().id(), server, key);
                    if (receipt != null) {
                        receipt(receipt, fingerprint);
                        var prior = ban(server, receipt.id());
                        if (!prior.principalId().equals(principal)) unavailable();
                        management(c, server, "server.ban.manage");
                        return created(prior.banId(), true);
                    }
                    new ResourceVersion(servers.share(server).revision()).requireIfMatch(expected);
                    reconcileScope(principal, server);
                    if (mapper.storedActive(principal, server) != null) conflict();
                    Instant time = now();
                    if (until != null && !time.isBefore(until)) invalid();
                    UUID id = BusinessIds.at(time);
                    var row =
                            new BanMapper.Ban(
                                    id,
                                    principal,
                                    server,
                                    c.caller().id(),
                                    text,
                                    time,
                                    until,
                                    "ACTIVE",
                                    0,
                                    null,
                                    null,
                                    null,
                                    "CHANNEL_UNAVAILABLE");
                    require(mapper.insertBan(row));
                    var pending = applications.pending(principal, server);
                    if (pending != null) {
                        if (pending.revision() == Long.MAX_VALUE) unavailable();
                        require(
                                reviews.decide(
                                        pending.id(), "REJECTED", "APPLICATION_REJECTED", time));
                        require(
                                reviews.insertSystemRejection(
                                        pending.id(), principal, server, id, time));
                        require(
                                mapper.audit(
                                        BusinessIds.at(time),
                                        actor.issuer(),
                                        null,
                                        "WHITELIST_APPLICATION_REVIEWED",
                                        pending.id(),
                                        "SERVER_BANNED",
                                        time,
                                        time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant()));
                    }
                    require(
                            mapper.insertBanReceipt(
                                    c.caller().id(),
                                    server,
                                    key,
                                    fingerprint,
                                    id,
                                    time,
                                    time.plusSeconds(86400)));
                    lifecycle.record(
                            principal,
                            server,
                            id,
                            "SERVER_BAN_CREATED",
                            "CHANNEL_UNAVAILABLE",
                            actor);
                    management(c, server, "server.ban.manage");
                    beforeExpiry(row);
                    return created(id, false);
                });
    }

    private GameExecutionStatus.Outcome<Created> created(UUID id, boolean repeated) {
        return new GameExecutionStatus.Outcome<>(
                new Created(id, repeated), GameExecutionStatus.from(executions.forBan(id)));
    }

    public GameExecutionStatus executionStatus(
            EntryActor actor, UUID server, UUID id, boolean own) {
        return browser(
                actor,
                false,
                !own,
                c -> {
                    var row = ban(server, id);
                    if (own) {
                        if (!row.principalId().equals(c.caller().id())) missing();
                    } else management(c, server, "server.ban.manage");
                    var result = GameExecutionStatus.from(executions.forBan(id));
                    if (!own) management(c, server, "server.ban.manage");
                    return result;
                });
    }

    public BanDetail lift(
            EntryActor actor,
            UUID server,
            UUID id,
            String reason,
            boolean confirmed,
            String expected) {
        return browser(
                actor,
                true,
                true,
                c -> {
                    management(c, server, "server.ban.manage");
                    var row = ban(server, id);
                    self(c, row.principalId());
                    String text = reason(reason, confirmed);
                    if (lifecycle.reconcile(row)) {
                        management(c, server, "server.ban.manage");
                        return view(mapper.ban(id));
                    }
                    banVersion(row, expected);
                    if (row.state().equals("LIFTED")) {
                        management(c, server, "server.ban.manage");
                        return view(row);
                    }
                    requireOpen(row);
                    lifecycle.end(row, "LIFTED", c.caller().id(), text, actor);
                    var result = view(mapper.ban(id));
                    management(c, server, "server.ban.manage");
                    beforeExpiry(row);
                    return result;
                });
    }

    public OwnAppeals ownAppeals(EntryActor actor, UUID server, UUID id) {
        return browser(
                actor,
                false,
                false,
                c -> {
                    var row = ban(server, id);
                    if (!row.principalId().equals(c.caller().id())) missing();
                    lifecycle.reconcile(row);
                    var cooldown = mapper.appealCooldown(id);
                    return new OwnAppeals(
                            view(mapper.ban(id)),
                            cooldown != null && now().isBefore(cooldown) ? cooldown : null,
                            text.project(
                                    "APPEAL",
                                    mapper.appeals(id),
                                    BanMapper.Appeal::appealId,
                                    (appeal, expired) -> view(appeal, null, expired)));
                });
    }

    public Created submitAppeal(
            EntryActor actor,
            UUID server,
            UUID id,
            String statement,
            boolean confirmed,
            String expected,
            String key) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    var row = ban(server, id);
                    if (!row.principalId().equals(c.caller().id())) missing();
                    if (!confirmed) invalid();
                    key(key);
                    String text = InputText.text(statement, 2000, true, true);
                    var receipt = mapper.appealReceipt(c.caller().id(), id, key);
                    if (receipt != null) {
                        receipt(receipt, digest(text));
                        return new Created(receipt.id(), true);
                    }
                    new ResourceVersion(row.revision()).requireIfMatch(expected);
                    if (!policy.effective(row)) conflict();
                    if (mapper.pending(id) != null) conflict();
                    var cooldown = mapper.appealCooldown(id);
                    if (cooldown != null && now().isBefore(cooldown))
                        throw new ApiException(ApiErrorCode.BAN_APPEAL_COOLDOWN);
                    Instant time = now();
                    UUID appeal = BusinessIds.at(time);
                    require(
                            mapper.insertAppeal(
                                    new BanMapper.Appeal(
                                            appeal,
                                            id,
                                            row.principalId(),
                                            server,
                                            text,
                                            time,
                                            "SUBMITTED",
                                            0,
                                            null,
                                            null,
                                            null)));
                    require(
                            mapper.insertAppealReceipt(
                                    c.caller().id(),
                                    id,
                                    key,
                                    digest(text),
                                    appeal,
                                    server,
                                    time,
                                    time.plusSeconds(86400)));
                    lifecycle.record(
                            row.principalId(),
                            server,
                            appeal,
                            "BAN_APPEAL_SUBMITTED",
                            "OWNER_CONFIRMED",
                            actor);
                    beforeExpiry(row);
                    return new Created(appeal, false);
                });
    }

    public AppealDetail appealDetail(EntryActor actor, UUID server, UUID id, boolean own) {
        return browser(
                actor,
                false,
                !own,
                c -> {
                    var row = appeal(server, id);
                    if (own) {
                        if (!row.principalId().equals(c.caller().id())) missing();
                    } else management(c, server, "server.ban_appeal.review");
                    lifecycle.reconcile(ban(server, row.banId()));
                    var result = view(mapper.appeal(id));
                    if (!own) management(c, server, "server.ban_appeal.review");
                    return result;
                });
    }

    public List<AppealDetail> queue(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    management(c, server, "server.ban_appeal.review");
                    for (var row : mapper.queue(server))
                        lifecycle.reconcile(ban(server, row.banId()));
                    var rows =
                            mapper.queue(server).stream()
                                    .filter(row -> !row.principalId().equals(c.caller().id()))
                                    .toList();
                    var people = new HashMap<UUID, ServerPerson>();
                    if (!rows.isEmpty())
                        for (var person :
                                servers.people(
                                        rows.stream()
                                                .map(BanMapper.Appeal::principalId)
                                                .distinct()
                                                .toList()))
                            people.put(person.principalId(), person);
                    var result =
                            text.project(
                                    "APPEAL",
                                    rows,
                                    BanMapper.Appeal::appealId,
                                    (row, expired) ->
                                            view(row, people.get(row.principalId()), expired));
                    management(c, server, "server.ban_appeal.review");
                    return result;
                });
    }

    public AppealDetail withdraw(
            EntryActor actor, UUID server, UUID id, boolean confirmed, String expected) {
        return browser(
                actor,
                false,
                false,
                c -> {
                    if (!confirmed) invalid();
                    var row = appeal(server, id);
                    if (!row.principalId().equals(c.caller().id())) missing();
                    var ban = ban(server, row.banId());
                    if (lifecycle.reconcile(ban)) return view(mapper.appeal(id));
                    TextRepresentation.require(
                            expected,
                            row.revision(),
                            text.fields("APPEAL", id),
                            TextRepresentation.APPEAL);
                    if (row.state().equals("WITHDRAWN")) return view(row);
                    if (!row.state().equals("SUBMITTED")) conflict();
                    require(mapper.endAppeal(id, "WITHDRAWN", now(), null, null));
                    lifecycle.record(
                            row.principalId(),
                            server,
                            id,
                            "BAN_APPEAL_WITHDRAWN",
                            "OWNER_CONFIRMED",
                            actor);
                    beforeExpiry(ban);
                    return view(mapper.appeal(id));
                });
    }

    public AppealDetail review(
            EntryActor actor,
            UUID server,
            UUID id,
            String decision,
            String note,
            String expectedBan,
            boolean confirmed,
            String expected) {
        if (!Set.of("ACCEPT", "REJECT").contains(decision == null ? "" : decision)) invalid();
        return browser(
                actor,
                decision.equals("ACCEPT"),
                true,
                c -> {
                    management(c, server, "server.ban_appeal.review");
                    var row = appeal(server, id);
                    self(c, row.principalId());
                    if (!confirmed) invalid();
                    String text = note == null ? null : InputText.text(note, 512, false, false);
                    if (note != null && note.length() > 512
                            || decision.equals("REJECT") && text == null) invalid();
                    var ban = ban(server, row.banId());
                    if (lifecycle.reconcile(ban)) {
                        var result = view(mapper.appeal(id));
                        management(c, server, "server.ban_appeal.review");
                        return result;
                    }
                    if (!row.state().equals("SUBMITTED")) {
                        management(c, server, "server.ban_appeal.review");
                        return view(row);
                    }
                    new ResourceVersion(row.revision()).requireIfMatch(expected);
                    if (ban.revision() != WhitelistApplicationService.revision(expectedBan))
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    requireOpen(ban);
                    Instant time = now();
                    require(
                            mapper.endAppeal(
                                    id,
                                    decision.equals("ACCEPT") ? "ACCEPTED" : "REJECTED",
                                    time,
                                    c.caller().id(),
                                    text));
                    if (decision.equals("ACCEPT")) {
                        require(
                                mapper.endBan(
                                        ban.banId(),
                                        "APPEAL_ACCEPTED",
                                        time,
                                        c.caller().id(),
                                        text == null ? "APPEAL_ACCEPTED" : text));
                        lifecycle.record(
                                row.principalId(),
                                server,
                                ban.banId(),
                                "SERVER_BAN_ENDED",
                                "APPEAL_ACCEPTED",
                                actor);
                    }
                    lifecycle.record(
                            row.principalId(), server, id, "BAN_APPEAL_REVIEWED", decision, actor);
                    var result = view(mapper.appeal(id));
                    management(c, server, "server.ban_appeal.review");
                    beforeExpiry(ban);
                    return result;
                });
    }

    private BanMapper.Ban ban(UUID server, UUID id) {
        var row = mapper.lockBan(id);
        if (row == null || !row.serverId().equals(server)) missing();
        return row;
    }

    private BanMapper.Appeal appeal(UUID server, UUID id) {
        var row = mapper.appeal(id);
        if (row == null || !row.serverId().equals(server)) missing();
        return row;
    }

    private void reconcileScope(UUID principal, UUID server) {
        var current = mapper.storedActive(principal, server);
        if (current != null) lifecycle.reconcile(current);
    }

    private void management(Context c, UUID server, String capability) {
        var proof =
                authority.resolve(
                        c.caller(), new AuthorizationRequest(capability, "SERVER", server));
        if (!proof.candidate() || proof.until() != null && !now().isBefore(proof.until()))
            missing();
    }

    private void known(UUID principal) {
        var row = facts.target(principal);
        if (row == null || !row.entered() || !row.issuer().equals(issuer) || row.terminal())
            missing();
    }

    private static void self(Context c, UUID principal) {
        if (principal.equals(c.caller().id())) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private <T> T browser(
            EntryActor actor, boolean recent, boolean ordinary, Function<Context, T> work) {
        try {
            var observed = access.current(actor.subject());
            if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
                throw new SsoStateUnavailableException();
            if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
                throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
            return access.withCurrent(
                    observed,
                    () ->
                            sessions.withCurrentLogin(
                                    actor.login(),
                                    login -> {
                                        if (!login.issuer().equals(actor.issuer())
                                                || !login.subject().equals(actor.subject()))
                                            throw new ApiException(
                                                    ApiErrorCode.AUTHENTICATION_REQUIRED);
                                        if (entry.pinLoginEpoch(
                                                        login.loginId(),
                                                        login.processGeneration(),
                                                        observed.state().stateEpoch())
                                                != 1)
                                            throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                        java.util.function.Supplier<T> command =
                                                () -> {
                                                    if (!entry.exclusiveGate()) unavailable();
                                                    var caller =
                                                            facts.own(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                    caller(caller);
                                                    facts.shareProfiles(List.of(caller.id()));
                                                    caller =
                                                            ordinary
                                                                    ? facts.ownWithReadiness(
                                                                            actor.issuer(),
                                                                            actor.subject())
                                                                    : facts.own(
                                                                            actor.issuer(),
                                                                            actor.subject());
                                                    caller(caller);
                                                    if (ordinary)
                                                        org.las.log.authorization.PeopleAdmission
                                                                .requireCaller(
                                                                        Boolean.TRUE.equals(
                                                                                caller.ready()));
                                                    var context = new Context(actor, caller);
                                                    return text.current(() -> work.apply(context));
                                                };
                                        if (!recent) return command.get();
                                        try {
                                            return passwords.withRecent(actor.login(), command);
                                        } catch (SecurityStateException expired) {
                                            throw new ApiException(
                                                    ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                        }
                                    }));
        } catch (ApiException denied) {
            failure(actor, denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException | SecurityStateException expected) {
            failure(actor, "SECURITY_STATE_UNAVAILABLE");
            throw expected;
        } catch (RuntimeException failure) {
            failure(actor, "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failure(EntryActor actor, String reason) {
        try {
            auditTx.execute(
                    status -> {
                        Instant time = now();
                        UUID event = BusinessIds.at(time);
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                "SERVER_BAN_ATTEMPT",
                                                null,
                                                "DENIED",
                                                reason,
                                                null,
                                                null,
                                                event.toString(),
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            unavailable();
        }
    }

    private static void caller(Facts row) {
        if (row == null || !row.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (row.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (row.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private List<BanDetail> history(UUID principal, UUID server) {
        return text.project(
                "BAN", mapper.history(principal, server), BanMapper.Ban::banId, this::view);
    }

    private BanDetail view(BanMapper.Ban row) {
        return view(row, text.fields("BAN", row.banId()));
    }

    private BanDetail view(BanMapper.Ban row, List<String> expired) {
        return new BanDetail(
                row.banId(),
                row.principalId(),
                row.serverId(),
                row.creatorId(),
                expired.contains("reason") ? null : row.reason(),
                row.createdAt(),
                row.expiresAt(),
                row.state(),
                Long.toString(row.revision()),
                row.endedAt(),
                row.endingActorId(),
                expired.contains("endingReason") ? null : row.endingReason(),
                row.emailStatus(),
                expired);
    }

    private AppealDetail view(BanMapper.Appeal row) {
        return view(row, null, text.fields("APPEAL", row.appealId()));
    }

    private AppealDetail view(BanMapper.Appeal row, ServerPerson person, List<String> expired) {
        return new AppealDetail(
                row.appealId(),
                row.banId(),
                row.principalId(),
                row.serverId(),
                expired.contains("statement") ? null : row.statement(),
                row.submittedAt(),
                row.state(),
                Long.toString(row.revision()),
                row.endedAt(),
                row.reviewerId(),
                expired.contains("note") ? null : row.note(),
                expired,
                person);
    }

    private static String reason(String text, boolean confirmed) {
        if (!confirmed || text == null || text.length() > 512) invalid();
        return InputText.text(text, 512, true, false);
    }

    private static void key(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private void receipt(BanMapper.Receipt receipt, String fingerprint) {
        if (!now().isBefore(receipt.expiresAt())
                || !Objects.equals(receipt.fingerprint(), fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    private void requireOpen(BanMapper.Ban row) {
        if (!row.state().equals("ACTIVE")) conflict();
        beforeExpiry(row);
    }

    private void beforeExpiry(BanMapper.Ban row) {
        if (row.expiresAt() != null && !now().isBefore(row.expiresAt())) conflict();
    }

    private void banVersion(BanMapper.Ban row, String expected) {
        TextRepresentation.require(
                expected, row.revision(), text.fields("BAN", row.banId()), TextRepresentation.BAN);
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

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
