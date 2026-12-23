package org.las.log.gateway.binding;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.execution.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/** Approved PREMIUM-only unlink. Never attributes an unbound same-UUID connection to this link. */
public final class PremiumIdentityReleaseService {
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

    private record Result(Released fact, Execution execution, Physical physical) {}

    private final PremiumReleaseMapper mapper;
    private final GatewayLoginMapper login;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public PremiumIdentityReleaseService(
            PremiumReleaseMapper mapper,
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
                principal -> {
                    var link = mapper.active(identity);
                    own(link, principal);
                    return new Detail(
                            link.id(),
                            "PREMIUM",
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
            String key,
            String request) {
        if (ref == null || expected < 0 || !confirmed) invalid();
        key(key);
        return browser(
                actor,
                true,
                true,
                principal -> {
                    if (!mapper.lock("premium-release-key:" + principal + ":" + key)) unavailable();
                    var receipt = mapper.receipt(principal, key);
                    if (receipt != null) {
                        var fields = receipt(receipt);
                        if (!fields[0].equals(ref.toString())
                                || !fields[1].equals(Long.toString(expected))) conflict();
                        return outcome(
                                result(
                                        mapper.operation(UUID.fromString(fields[2]), principal),
                                        true));
                    }
                    var initial = mapper.link(ref);
                    own(initial, principal);
                    if (!initial.state().equals("ACTIVE"))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var affected = mapper.affected(ref, principal);
                    for (var owner : affected) {
                        if (login.lockNative(owner.gateway(), owner.handle()) == null)
                            unavailable();
                    }
                    if (!mapper.lock("minecraft-identity:PREMIUM:" + initial.identity()))
                        unavailable();
                    var current = mapper.active(initial.identity());
                    own(current, principal);
                    if (!current.id().equals(ref))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (current.revision() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    Instant at = now();
                    UUID operation = BusinessIds.at(at);
                    require(mapper.release(ref, principal, expected, at));
                    var released = mapper.link(ref);
                    if (released == null
                            || !released.state().equals("RELEASED")
                            || released.revision() != expected + 1) unavailable();
                    for (var owner : affected) {
                        require(mapper.end(owner.connection(), ref, at));
                        login.endAttempts(owner.gateway(), owner.handle());
                        mapper.endChallenges(owner.connection());
                        var ended = login.connection(owner.connection());
                        var attempt = login.attempt(owner.attempt());
                        if (ended == null
                                || !ended.state().equals("ENDED")
                                || attempt == null
                                || !attempt.state().equals("ENDED")
                                || !mapper.challengesEnded(owner.connection())) unavailable();
                    }
                    var fact =
                            new Released(
                                    operation,
                                    ref,
                                    "PREMIUM",
                                    initial.identity(),
                                    "RELEASED",
                                    Long.toString(released.revision()),
                                    at,
                                    false);
                    require(
                            mapper.insert(
                                    operation,
                                    principal,
                                    ref
                                            + "|"
                                            + initial.identity()
                                            + "|"
                                            + released.revision()
                                            + "|"
                                            + at,
                                    affected.size(),
                                    at,
                                    at.plusSeconds(90L * 86400)));
                    if (mapper.capture(operation, ref) != affected.size()) unavailable();
                    UUID event = BusinessIds.at(at);
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            issuer,
                                            actor.subject(),
                                            "MINECRAFT_PREMIUM_IDENTITY_RELEASED",
                                            ref,
                                            "SUCCEEDED",
                                            "PREMIUM_UNLINK_CONFIRMED",
                                            null,
                                            null,
                                            request,
                                            at,
                                            at.plusSeconds(90L * 86400))));
                    require(
                            entry.publish(
                                    event, principal, "MINECRAFT_PREMIUM_IDENTITY_RELEASED", at));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    principal,
                                    key,
                                    ref + "|" + expected + "|" + operation,
                                    at,
                                    at.plusSeconds(86400)));
                    return outcome(result(mapper.operation(operation, principal), false));
                });
    }

    public Status status(EntryActor actor, UUID operation) {
        if (operation == null) invalid();
        return browser(
                actor,
                false,
                false,
                principal -> status(result(mapper.operation(operation, principal), false)));
    }

    public Status byKey(EntryActor actor, String key) {
        key(key);
        return browser(
                actor,
                false,
                false,
                principal -> {
                    var receipt = mapper.receipt(principal, key);
                    if (receipt == null) missing();
                    return status(
                            result(
                                    mapper.operation(
                                            UUID.fromString(receipt(receipt)[2]), principal),
                                    false));
                });
    }

    private Result result(PremiumReleaseMapper.Operation row, boolean repeated) {
        if (row == null || row.payload() == null) missing();
        var commands = mapper.commands(row.id());
        if (commands.size() != row.expectedCommands()) unavailable();
        long pending = 0, closed = 0;
        for (var command : commands) {
            if (command.state().equals("PENDING")) pending++;
            else if (!command.state().equals("APPLIED")) unavailable();
            if (command.physicalClosedAt() != null) closed++;
        }
        if (pending == 0) {
            if (!now().isBefore(row.retainUntil())) missing();
            time.before(row.retainUntil());
        }
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 4) unavailable();
        var fact =
                new Released(
                        row.id(),
                        UUID.fromString(f[0]),
                        "PREMIUM",
                        UUID.fromString(f[1]),
                        "RELEASED",
                        f[2],
                        Instant.parse(f[3]),
                        repeated);
        return new Result(
                fact,
                new Execution(
                        pending > 0
                                ? "ENFORCEMENT_PENDING"
                                : commands.isEmpty() ? "NOT_REQUIRED" : "APPLIED",
                        Long.toString(pending),
                        Long.toString(commands.size() - pending)),
                new Physical(
                        commands.isEmpty()
                                ? "NOT_REQUIRED"
                                : closed == commands.size() ? "PHYSICAL_CLOSED" : "UNKNOWN"));
    }

    private static Status status(Result result) {
        var f = result.fact();
        return new Status(
                f.operationRef(),
                f.linkRef(),
                "PREMIUM",
                f.identityUuid(),
                "RELEASED",
                f.revision(),
                f.releasedAt(),
                result.execution(),
                result.physical());
    }

    private static GameExecutionStatus.Outcome<Released> outcome(Result result) {
        return new GameExecutionStatus.Outcome<>(
                result.fact(),
                new GameExecutionStatus(
                        result.execution().state(),
                        result.execution().pendingCommands(),
                        result.execution().appliedCommands()));
    }

    private String[] receipt(PremiumReleaseMapper.Receipt row) {
        if (row.payload() == null || !now().isBefore(row.expiresAt())) conflict();
        time.before(row.expiresAt());
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 3) unavailable();
        return f;
    }

    private <T> T browser(EntryActor actor, boolean write, boolean recent, Function<UUID, T> work) {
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
                                                T result = work.apply(principal);
                                                if (!principal.equals(authority(actor)))
                                                    unavailable();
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

    private static void own(PremiumReleaseMapper.Link link, UUID principal) {
        if (link == null || !principal.equals(link.principal())) missing();
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static void require(int count) {
        if (count != 1) unavailable();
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
