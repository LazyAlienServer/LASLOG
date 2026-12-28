package org.las.log.server;

import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class ServerManagementService {
    public record Detail(
            UUID serverId,
            String name,
            String summary,
            String state,
            String intake,
            String revision,
            String rulesVersion,
            String rules,
            List<ServerLink> links,
            ServerPresentation presentation) {}

    public record Item(
            UUID serverId,
            String name,
            String revision,
            String source,
            Instant assignmentExpiresAt) {}

    public record Managed(boolean platformAdministrator, List<Item> items) {}

    public record Created(UUID serverId, boolean repeated) {}

    public record Role(UUID assignmentId, UUID principalId, String state, Instant expiresAt) {}

    public record RosterRole(
            UUID assignmentId,
            UUID principalId,
            String state,
            Instant expiresAt,
            String kind,
            String handle,
            String displayName,
            boolean hasAvatar) {}

    private record Context(EntryActor actor, Facts caller, boolean platform) {}

    private final ServerMapper mapper;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final ServerAuthority authority;
    private final ServerAssignmentLifecycle lifecycle;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public ServerManagementService(
            ServerMapper mapper,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            ServerAssignmentLifecycle lifecycle,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.entry = entry;
        this.facts = facts;
        this.authority = authority;
        this.lifecycle = lifecycle;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Managed managed(EntryActor actor) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                context -> {
                    if (!context.caller().member()) return new Managed(false, List.of());
                    var rows = mapper.managed(context.caller().id(), context.platform(), now());
                    requireManagedLimit(rows.size());
                    var items =
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Item(
                                                            row.id(),
                                                            row.name(),
                                                            Long.toString(row.revision()),
                                                            context.platform()
                                                                    ? "SYSTEM_ROLE"
                                                                    : "SCOPED_ASSIGNMENT",
                                                            row.assignmentEnd()))
                                    .toList();
                    if (!context.platform()) {
                        // A role that expires during this read invalidates the whole snapshot.
                        Instant at = now();
                        for (var row : rows)
                            requireManagedWindow(at, row.assignmentStart(), row.assignmentEnd());
                    }
                    return new Managed(context.platform(), items);
                });
    }

    public boolean hasManagedServer(EntryActor actor) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                context -> {
                    if (!context.caller().member()) return false;
                    var presence =
                            mapper.managedPresence(
                                    context.caller().id(), context.platform(), now());
                    requireManagedLimit(presence.rowCount());
                    if (!context.platform()) {
                        // Every assignment in the capped snapshot must still be current.
                        Instant at = now();
                        if (presence.rowCount() != 0)
                            requireManagedWindow(
                                    at, presence.latestStart(), presence.earliestEnd());
                    }
                    return presence.rowCount() != 0;
                });
    }

    private static void requireManagedLimit(long count) {
        if (count > 100) unavailable();
    }

    private static void requireManagedWindow(Instant at, Instant start, Instant end) {
        if (at.isBefore(start) || end != null && !at.isBefore(end))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public Detail detail(EntryActor actor, UUID id) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                context -> {
                    var row = readable(context, id, false);
                    var result = view(row);
                    readable(context, id, false);
                    return result;
                });
    }

    public List<RosterRole> roles(EntryActor actor, UUID id) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                context -> {
                    readable(context, id, false);
                    var rows = mapper.assignments(id);
                    if (rows.size() > 100) unavailable();
                    var people = new HashMap<UUID, ServerPerson>();
                    if (!rows.isEmpty())
                        for (var person :
                                mapper.people(
                                        rows.stream()
                                                .map(ServerMapper.Assignment::principalId)
                                                .distinct()
                                                .toList()))
                            people.put(person.principalId(), person);
                    Instant at = now();
                    var result =
                            rows.stream()
                                    .map(
                                            role -> {
                                                var person = people.get(role.principalId());
                                                if (person == null)
                                                    throw new ApiException(
                                                            ApiErrorCode
                                                                    .AUTHORIZATION_STATE_UNAVAILABLE);
                                                String state =
                                                        role.state().equals("ACTIVE")
                                                                        && role.expiresAt() != null
                                                                        && !at.isBefore(
                                                                                role.expiresAt())
                                                                ? "EXPIRED"
                                                                : role.state();
                                                return new RosterRole(
                                                        role.id(),
                                                        role.principalId(),
                                                        state,
                                                        role.expiresAt(),
                                                        person.kind(),
                                                        person.handle(),
                                                        person.displayName(),
                                                        person.hasAvatar());
                                            })
                                    .toList();
                    readable(context, id, false);
                    return result;
                });
    }

    public Created create(
            EntryActor actor,
            String name,
            String summary,
            boolean confirmed,
            String key,
            String requestId) {
        return mutation(
                actor,
                null,
                requestId,
                () -> {
                    confirm(confirmed);
                    String normalized = InputText.text(name, 64, true, false),
                            about = InputText.text(summary, 500, false, true);
                    if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
                    return browser(
                            actor,
                            List.of(),
                            true,
                            true,
                            context -> {
                                requirePlatform(context);
                                mapper.lockKey(context.caller().id() + ":" + key);
                                String fingerprint = fingerprint(normalized, about);
                                var receipt = mapper.receipt(context.caller().id(), key);
                                if (receipt != null) {
                                    if (!now().isBefore(receipt.expiresAt())
                                            || !Objects.equals(receipt.fingerprint(), fingerprint))
                                        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                                    return new Created(receipt.serverId(), true);
                                }
                                if (mapper.atServerLimit(100)) unavailable();
                                Instant time = now();
                                UUID id = BusinessIds.at(time);
                                require(
                                        mapper.insert(
                                                new ServerMapper.Row(
                                                        id,
                                                        normalized,
                                                        about,
                                                        "ACTIVE",
                                                        "PAUSED",
                                                        0,
                                                        null,
                                                        0,
                                                        time,
                                                        time)));
                                require(
                                        mapper.receiptInsert(
                                                context.caller().id(),
                                                key,
                                                fingerprint,
                                                id,
                                                time,
                                                time.plusSeconds(86400)));
                                record(context, id, "SERVER_CREATED", requestId);
                                return new Created(id, false);
                            });
                });
    }

    public Detail profile(
            EntryActor actor,
            UUID id,
            String name,
            String summary,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    confirm(confirmed);
                    String normalized = InputText.text(name, 64, true, false),
                            about = InputText.text(summary, 500, false, true);
                    return edit(
                            actor,
                            id,
                            "server.profile.update",
                            expected,
                            context -> {
                                var row = mapper.get(id);
                                if (!row.name().equals(normalized)
                                        || !Objects.equals(row.summary(), about)) {
                                    require(mapper.profile(id, normalized, about, now()));
                                    record(context, id, "SERVER_PROFILE_CHANGED", requestId);
                                }
                                return view(mapper.get(id));
                            });
                });
    }

    public Detail presentation(
            EntryActor actor,
            UUID id,
            String address,
            List<ServerPresentation.Field> fields,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    confirm(confirmed);
                    var normalized = ServerPresentation.normalize(address, fields);
                    return edit(
                            actor,
                            id,
                            "server.profile.update",
                            expected,
                            context -> {
                                var current = ServerPresentation.from(mapper.presentation(id));
                                if (!current.equals(normalized)) {
                                    require(
                                            mapper.updatePresentation(
                                                    id,
                                                    normalized.connectionAddressOverride(),
                                                    normalized.fieldsJson(),
                                                    now()));
                                    record(context, id, "SERVER_PROFILE_CHANGED", requestId);
                                    return view(mapper.get(id), normalized);
                                }
                                return view(mapper.get(id), current);
                            });
                });
    }

    public Detail rules(
            EntryActor actor,
            UUID id,
            String text,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    confirm(confirmed);
                    String body = InputText.text(text, 10000, true, true);
                    return edit(
                            actor,
                            id,
                            "server.rules.manage",
                            expected,
                            context -> {
                                var row = mapper.get(id);
                                var current =
                                        row.rulesId() == null ? null : mapper.rules(row.rulesId());
                                if (current == null || !current.body().equals(body)) {
                                    if (row.rulesVersion() == Long.MAX_VALUE) unavailable();
                                    Instant time = now();
                                    UUID rules = BusinessIds.at(time);
                                    require(
                                            mapper.insertRules(
                                                    new ServerMapper.Rules(
                                                            rules,
                                                            id,
                                                            row.rulesVersion() + 1,
                                                            body,
                                                            context.caller().id(),
                                                            time)));
                                    require(
                                            mapper.currentRules(
                                                    id, rules, row.rulesVersion() + 1, time));
                                    record(context, id, "SERVER_RULES_PUBLISHED", requestId);
                                }
                                return view(mapper.get(id));
                            });
                });
    }

    public Detail resources(
            EntryActor actor,
            UUID id,
            List<ServerLink> links,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    confirm(confirmed);
                    if (links == null
                            || links.size() > 20
                            || links.stream().anyMatch(Objects::isNull)) invalid();
                    var normalized =
                            links.stream()
                                    .map(
                                            link ->
                                                    new ServerLink(
                                                            InputText.text(
                                                                    link.label(), 64, true, false),
                                                            resourceUrl(link.url())))
                                    .toList();
                    return edit(
                            actor,
                            id,
                            "server.resources.manage",
                            expected,
                            context -> {
                                if (!mapper.links(id).equals(normalized)) {
                                    mapper.clearLinks(id);
                                    if (!normalized.isEmpty()
                                            && mapper.insertLinks(id, normalized)
                                                    != normalized.size()) unavailable();
                                    require(mapper.advance(id, now()));
                                    record(context, id, "SERVER_RESOURCES_CHANGED", requestId);
                                }
                                return view(mapper.get(id));
                            });
                });
    }

    public Detail intake(
            EntryActor actor,
            UUID id,
            String intake,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    reason(reason, confirmed);
                    if (!Set.of("OPEN", "PAUSED").contains(intake)) invalid();
                    return edit(
                            actor,
                            id,
                            "server.application_intake.manage",
                            expected,
                            context -> {
                                var row = mapper.get(id);
                                if (intake.equals("OPEN") && row.rulesId() == null)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                if (!row.intake().equals(intake)) {
                                    require(mapper.intake(id, intake, now()));
                                    record(context, id, "SERVER_INTAKE_CHANGED", requestId, reason);
                                }
                                return view(mapper.get(id));
                            });
                });
    }

    public Role assign(
            EntryActor actor,
            UUID id,
            UUID principal,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    reason(reason, confirmed);
                    browser(
                            actor,
                            List.of(),
                            false,
                            false,
                            context -> {
                                requirePlatform(context);
                                return null;
                            });
                    var target = facts.target(principal);
                    if (target == null || !target.entered() || !issuer.equals(target.issuer()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var observed = access.current(target.subject());
                    return browser(
                            actor,
                            List.of(observed),
                            true,
                            true,
                            context -> {
                                requirePlatform(context);
                                var row = readable(context, id, true);
                                active(row);
                                version(row, expected);
                                facts.shareProfiles(List.of(principal));
                                var current = facts.targetWithReadiness(principal);
                                if (current == null
                                        || !current.issuer().equals(target.issuer())
                                        || !current.subject().equals(target.subject())
                                        || !current.member()
                                        || current.suspended()
                                        || current.terminal()
                                        || observed.state().decision()
                                                != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                lifecycle.expireServer(id);
                                var existing = mapper.effective(id, principal, now());
                                if (existing != null) {
                                    if (Objects.equals(existing.expiresAt(), precision(expires)))
                                        return role(existing);
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                }
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        Boolean.TRUE.equals(current.ready()));
                                if (mapper.atAssignmentLimit(id, 100)) unavailable();
                                Instant time = now();
                                if (expires != null && !precision(expires).isAfter(time)) invalid();
                                var assignment =
                                        new ServerMapper.Assignment(
                                                BusinessIds.at(time),
                                                id,
                                                principal,
                                                time,
                                                precision(expires),
                                                "ACTIVE",
                                                null);
                                require(mapper.insertAssignment(assignment));
                                require(mapper.advance(id, time));
                                lifecycle.record(assignment, "CREATED", reason, actor, requestId);
                                if (expires != null && !now().isBefore(precision(expires)))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                return role(assignment);
                            });
                });
    }

    public Role revoke(
            EntryActor actor,
            UUID id,
            UUID assignmentId,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    reason(reason, confirmed);
                    return browser(
                            actor,
                            List.of(),
                            true,
                            true,
                            context -> {
                                requirePlatform(context);
                                var row = readable(context, id, true);
                                active(row);
                                version(row, expected);
                                var assignment = mapper.lockAssignment(assignmentId);
                                if (assignment == null || !assignment.serverId().equals(id))
                                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                if (assignment.state().equals("REVOKED")) return role(assignment);
                                if (!assignment.state().equals("ACTIVE"))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                if (assignment.expiresAt() != null
                                        && !now().isBefore(assignment.expiresAt()))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                lifecycle.end(assignment, "REVOKED", reason, actor, requestId);
                                return role(mapper.assignment(assignmentId));
                            });
                });
    }

    private Detail edit(
            EntryActor actor,
            UUID id,
            String capability,
            String expected,
            Function<Context, Detail> work) {
        return browser(
                actor,
                List.of(),
                true,
                false,
                context -> {
                    var row = readable(context, id, true);
                    active(row);
                    version(row, expected);
                    var result = work.apply(context);
                    recheck(context, id, capability);
                    return result;
                });
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> extra,
            boolean exclusive,
            boolean recent,
            Function<Context, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var evidence = new ArrayList<>(extra);
        evidence.add(observed);
        return access.withCurrentAll(
                evidence,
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
                                                if (!(exclusive
                                                        ? entry.exclusiveGate()
                                                        : entry.shareGate())) unavailable();
                                                var caller =
                                                        exclusive
                                                                ? facts.ownWithReadiness(
                                                                        actor.issuer(),
                                                                        actor.subject())
                                                                : facts.own(
                                                                        actor.issuer(),
                                                                        actor.subject());
                                                if (caller == null || !caller.entered())
                                                    throw new ApiException(
                                                            ApiErrorCode.ACCESS_DENIED);
                                                if (caller.terminal())
                                                    throw new ApiException(
                                                            ApiErrorCode.SSO_ACCESS_DENIED);
                                                if (caller.suspended())
                                                    throw new ApiException(
                                                            ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
                                                if (!exclusive) {
                                                    facts.shareProfiles(List.of(caller.id()));
                                                    caller =
                                                            facts.ownWithReadiness(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                }
                                                org.las.log.authorization.PeopleAdmission
                                                        .requireCaller(
                                                                Boolean.TRUE.equals(
                                                                        caller.ready()));
                                                return work.apply(
                                                        new Context(
                                                                actor,
                                                                caller,
                                                                caller.member()
                                                                        && caller.administrator()));
                                            };
                                    if (!recent) return command.get();
                                    try {
                                        return passwords.withRecent(actor.login(), command);
                                    } catch (SecurityStateException required) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    private ServerMapper.Row readable(Context context, UUID id, boolean update) {
        var row = update ? mapper.lock(id) : mapper.share(id);
        if (row == null || !context.caller().member())
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (!context.platform()) {
            var role = mapper.effective(id, context.caller().id(), now());
            if (role == null || (role.expiresAt() != null && !now().isBefore(role.expiresAt())))
                throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        }
        return row;
    }

    private void recheck(Context context, UUID id, String key) {
        var request = new AuthorizationRequest(key, "SERVER", id);
        var proof = authority.resolve(context.caller(), request);
        if (!proof.candidate()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void requirePlatform(Context context) {
        if (!context.platform()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private Detail view(ServerMapper.Row row) {
        return view(row, ServerPresentation.from(mapper.presentation(row.id())));
    }

    private Detail view(ServerMapper.Row row, ServerPresentation presentation) {
        var rule = row.rulesId() == null ? null : mapper.rules(row.rulesId());
        return new Detail(
                row.id(),
                row.name(),
                row.summary(),
                row.state(),
                row.intake(),
                Long.toString(row.revision()),
                Long.toString(row.rulesVersion()),
                rule == null ? null : rule.body(),
                List.copyOf(mapper.links(row.id())),
                presentation);
    }

    private void record(Context context, UUID server, String action, String requestId) {
        record(context, server, action, requestId, "MANAGEMENT_CONFIRMED");
    }

    private void record(
            Context context, UUID server, String action, String requestId, String reason) {
        Instant time = now();
        UUID event = BusinessIds.at(time);
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                context.actor().issuer(),
                                context.actor().subject(),
                                action,
                                server,
                                "SUCCEEDED",
                                reason,
                                null,
                                null,
                                requestId,
                                time,
                                time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
        var recipients = new TreeSet<UUID>();
        recipients.add(context.caller().id());
        for (var role : mapper.assignments(server))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(entry.publish(event, recipient, "SERVER_CONFIGURATION_CHANGED", time));
    }

    private <T> T mutation(
            EntryActor actor, UUID target, String requestId, java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException denied) {
            failure(actor, target, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (SecurityStateException ended) {
            failure(actor, target, requestId, "DENIED", "SESSION_EXPIRED");
            throw ended;
        } catch (RuntimeException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failure(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        auditTx.execute(
                status -> {
                    Instant time = now();
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(time),
                                            actor.issuer(),
                                            actor.subject(),
                                            "SERVER_MANAGEMENT_ATTEMPT",
                                            target,
                                            outcome,
                                            reason,
                                            null,
                                            null,
                                            requestId,
                                            time,
                                            time.plusSeconds(90 * 86400L))));
                    return null;
                });
    }

    private static String fingerprint(String name, String summary) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            (name.length()
                                                            + ":"
                                                            + name
                                                            + ":"
                                                            + (summary == null
                                                                    ? "-1:"
                                                                    : summary.length()
                                                                            + ":"
                                                                            + summary))
                                                    .getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException();
        }
    }

    private static Role role(ServerMapper.Assignment row) {
        return new Role(row.id(), row.principalId(), row.state(), row.expiresAt());
    }

    private static void version(ServerMapper.Row row, String expected) {
        new ResourceVersion(row.revision()).requireIfMatch(expected);
        if (row.revision() == Long.MAX_VALUE) unavailable();
    }

    private static void active(ServerMapper.Row row) {
        if (!row.state().equals("ACTIVE")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static String resourceUrl(String value) {
        String normalized = InputText.text(value, 2048, true, false);
        try {
            var uri = URI.create(normalized);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || !uri.equals(uri.normalize())
                    || normalized.codePoints().anyMatch(Character::isWhitespace)) invalid();
            String ascii = uri.toASCIIString();
            if (ascii.length() > 2048) invalid();
            return ascii;
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void reason(String reason, boolean confirmed) {
        confirm(confirmed);
        if (reason == null
                || reason.isBlank()
                || reason.length() > 512
                || reason.chars().anyMatch(Character::isISOControl)) invalid();
    }

    private static void confirm(boolean confirmed) {
        if (!confirmed) invalid();
    }

    private static Instant precision(Instant time) {
        return time == null ? null : time.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private Instant now() {
        return precision(clock.instant());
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
