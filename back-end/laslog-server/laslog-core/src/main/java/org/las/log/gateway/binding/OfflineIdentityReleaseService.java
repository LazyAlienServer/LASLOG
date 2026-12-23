package org.las.log.gateway.binding;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/** Settled OFFLINE owner release only; no PREMIUM or compatibility-route administration. */
public final class OfflineIdentityReleaseService {
    public record Detail(
            UUID linkRef,
            String mode,
            UUID identityUuid,
            String state,
            String revision,
            Instant linkedAt) {}

    public record Released(
            UUID operationRef,
            UUID linkRef,
            String mode,
            UUID identityUuid,
            String state,
            String revision,
            Instant releasedAt,
            boolean repeated) {}

    public record Execution(String state, String pendingCommands, String appliedCommands) {}

    public record Physical(String state) {}

    public record Status(
            UUID operationRef,
            UUID linkRef,
            String mode,
            UUID identityUuid,
            String state,
            String revision,
            Instant releasedAt,
            Execution execution,
            Physical physical) {}

    private record Context(EntryActor actor, UUID principal) {}

    private final OfflineReleaseMapper mapper;
    private final GatewayLoginMapper login;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public OfflineIdentityReleaseService(
            OfflineReleaseMapper mapper,
            GatewayLoginMapper login,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.mapper = mapper;
        this.login = login;
        this.entry = entry;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    public Detail detail(EntryActor actor, UUID identity) {
        return browser(
                actor,
                false,
                false,
                context -> {
                    var link = mapper.active(identity);
                    own(link, context.principal());
                    return new Detail(
                            link.id(),
                            "OFFLINE",
                            link.identity(),
                            "ACTIVE",
                            Long.toString(link.revision()),
                            link.createdAt());
                });
    }

    public GameExecutionStatus.Outcome<Released> release(
            EntryActor actor,
            UUID ref,
            long expected,
            boolean confirmed,
            boolean acknowledged,
            String key,
            String requestId) {
        if (ref == null
                || expected < 0
                || !confirmed
                || !acknowledged
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        return browser(
                actor,
                true,
                true,
                context -> {
                    if (!mapper.lock("offline-release-key:" + context.principal() + ":" + key))
                        unavailable();
                    var receipt = mapper.receipt(context.principal(), key);
                    if (receipt != null) {
                        if (receipt.payload() == null || !now().isBefore(receipt.expiresAt()))
                            conflict();
                        String[] fields = receipt.payload().split("\\|", -1);
                        if (fields.length != 3
                                || !fields[0].equals(ref.toString())
                                || !fields[1].equals(Long.toString(expected))) conflict();
                        var fact =
                                fact(
                                        mapper.operationRead(
                                                UUID.fromString(fields[2]), context.principal()),
                                        false);
                        return outcome(
                                new Released(
                                        fact.operationRef(),
                                        fact.linkRef(),
                                        "OFFLINE",
                                        fact.identityUuid(),
                                        "RELEASED",
                                        fact.revision(),
                                        fact.releasedAt(),
                                        true));
                    }
                    var initial = mapper.link(ref);
                    own(initial, context.principal());
                    if (!initial.state().equals("ACTIVE"))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var affected = mapper.affected(initial.identity(), initial.id());
                    for (var owner : affected) {
                        if (login.lockNative(owner.gateway(), owner.handle()) == null)
                            unavailable();
                    }
                    for (String name :
                            affected.stream()
                                    .map(owner -> owner.name().toLowerCase(Locale.ROOT))
                                    .distinct()
                                    .sorted()
                                    .toList()) {
                        if (!mapper.lock("minecraft-route:" + name)) unavailable();
                        mapper.route(name);
                    }
                    if (!mapper.lock("minecraft-identity:OFFLINE:" + initial.identity()))
                        unavailable();
                    var current = mapper.active(initial.identity());
                    own(current, context.principal());
                    if (!current.id().equals(ref))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (current.revision() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    Instant at = now();
                    UUID operation = BusinessIds.at(at);
                    require(mapper.release(ref, expected, at));
                    var terminal = mapper.link(ref);
                    if (terminal == null
                            || !terminal.state().equals("RELEASED")
                            || terminal.revision() != expected + 1) unavailable();
                    for (var owner : affected) {
                        var row = login.connection(owner.connection());
                        if (row != null && !row.state().equals("ENDED")) {
                            if (mapper.queue(owner.connection(), ref) == null) unavailable();
                            require(mapper.endConnection(owner.connection(), at));
                            mapper.endAttempt(owner.attempt());
                            mapper.endChallenges(owner.connection());
                            if (!login.connection(owner.connection()).state().equals("ENDED")
                                    || !login.attempt(owner.attempt()).state().equals("ENDED")
                                    || !mapper.challengesEnded(owner.connection())) unavailable();
                        }
                    }
                    var result =
                            new Released(
                                    operation,
                                    ref,
                                    "OFFLINE",
                                    initial.identity(),
                                    "RELEASED",
                                    Long.toString(terminal.revision()),
                                    at,
                                    false);
                    String payload = encode(result);
                    require(
                            mapper.operation(
                                    operation,
                                    context.principal(),
                                    payload,
                                    at,
                                    at.plusSeconds(90L * 86400)));
                    mapper.captureCommands(operation, ref);
                    if (!mapper.exactCommandSet(
                            operation,
                            ref,
                            affected.stream()
                                    .map(OfflineReleaseMapper.Native::connection)
                                    .toList())) unavailable();
                    UUID event = BusinessIds.at(at);
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            issuer,
                                            actor.subject(),
                                            "MINECRAFT_OFFLINE_IDENTITY_RELEASED",
                                            ref,
                                            "SUCCEEDED",
                                            "SAVE_HANDOVER_ACKNOWLEDGED",
                                            null,
                                            null,
                                            requestId,
                                            at,
                                            at.plusSeconds(90L * 86400))));
                    require(
                            entry.publish(
                                    event,
                                    context.principal(),
                                    "MINECRAFT_OFFLINE_IDENTITY_RELEASED",
                                    at));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    context.principal(),
                                    key,
                                    ref + "|" + expected + "|" + operation,
                                    at,
                                    at.plusSeconds(86400)));
                    return outcome(result);
                });
    }

    public Status status(EntryActor actor, UUID operation) {
        return browser(
                actor,
                false,
                false,
                context -> {
                    var fact = fact(mapper.operationRead(operation, context.principal()), true);
                    var counts = counts(operation);
                    String execution =
                            counts.pending() > 0
                                    ? "ENFORCEMENT_PENDING"
                                    : counts.applied() > 0 ? "APPLIED" : "NOT_REQUIRED";
                    String physical =
                            counts.requiredClose() == 0
                                    ? "NOT_REQUIRED"
                                    : counts.requiredClose() == counts.closed()
                                            ? "PHYSICAL_CLOSED"
                                            : "UNKNOWN";
                    return new Status(
                            fact.operationRef(),
                            fact.linkRef(),
                            "OFFLINE",
                            fact.identityUuid(),
                            "RELEASED",
                            fact.revision(),
                            fact.releasedAt(),
                            new Execution(
                                    execution,
                                    Long.toString(counts.pending()),
                                    Long.toString(counts.applied())),
                            new Physical(physical));
                });
    }

    private GameExecutionStatus.Outcome<Released> outcome(Released released) {
        var c = counts(released.operationRef());
        return new GameExecutionStatus.Outcome<>(
                released,
                new GameExecutionStatus(
                        c.pending() > 0
                                ? "ENFORCEMENT_PENDING"
                                : c.applied() > 0 ? "APPLIED" : "NOT_REQUIRED",
                        Long.toString(c.pending()),
                        Long.toString(c.applied())));
    }

    private OfflineReleaseMapper.Counts counts(UUID operation) {
        var c = mapper.counts(operation);
        if (c == null || c.missing() > 0) unavailable();
        return c;
    }

    private Released fact(OfflineReleaseMapper.Operation row, boolean retained) {
        if (row == null || row.payload() == null) missing();
        var c = counts(row.id());
        if (retained && c.pending() == 0) {
            if (!now().isBefore(row.retainUntil())) missing();
            time.before(row.retainUntil());
        }
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 4) unavailable();
        return new Released(
                row.id(),
                UUID.fromString(f[0]),
                "OFFLINE",
                UUID.fromString(f[1]),
                "RELEASED",
                f[2],
                Instant.parse(f[3]),
                false);
    }

    private static String encode(Released r) {
        return r.linkRef() + "|" + r.identityUuid() + "|" + r.revision() + "|" + r.releasedAt();
    }

    private <T> T browser(
            EntryActor actor, boolean write, boolean recent, Function<Context, T> work) {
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
                                session -> {
                                    if (!issuer.equals(session.issuer())
                                            || !actor.subject().equals(session.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    session.loginId(),
                                                    session.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    java.util.function.Supplier<T> command =
                                            () -> {
                                                if (!(write
                                                        ? entry.exclusiveGate()
                                                        : entry.shareGate())) unavailable();
                                                UUID principal = authority(actor);
                                                T result =
                                                        work.apply(new Context(actor, principal));
                                                authority(actor);
                                                time.before(observed.validUntil());
                                                return result;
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

    private UUID authority(EntryActor actor) {
        var p = entry.findPrincipal(issuer, actor.subject());
        PlatformAuthority.require(
                "minecraft.identity_link.self.manage",
                p,
                p == null ? null : entry.profile(p.id()),
                false);
        return p.id();
    }

    private static void own(OfflineReleaseMapper.Link link, UUID principal) {
        if (link == null || !link.principal().equals(principal)) missing();
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void require(int n) {
        if (n != 1) unavailable();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }
}
