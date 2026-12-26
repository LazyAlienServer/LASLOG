package org.las.log.identity.session;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.identity.access.*;
import org.las.log.identity.session.infrastructure.persistence.OwnSecurityMapper;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/**
 * Own local browser custody and active mode-specific identity display; never game/SSO termination.
 */
public final class OwnSecurityService {
    public record Browser(
            UUID sessionRef,
            boolean current,
            boolean persistent,
            String revision,
            Instant createdAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}

    public record Browsers(
            Instant observedAt, Browser currentSession, List<Browser> items, String nextCursor) {}

    public record Account(String serviceAccess, String relationship, String platformAccess) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identity(
            String mode,
            UUID identityUuid,
            Instant linkedAt,
            UUID linkRef,
            String gameName,
            boolean defaultDisplay,
            Instant lastObservedAt,
            Long playtimeSeconds) {}

    public record Identities(
            Instant observedAt, Account account, List<Identity> items, String nextCursor) {}

    public record Ended(
            UUID sessionRef,
            boolean current,
            String revision,
            Instant endedAt,
            boolean repeated,
            String localState,
            String remoteTokenCleanup) {}

    public record EndResult(Ended data, UUID targetLogin) {}

    private record Context(
            LoginFacts login, EntrySubjects.Principal principal, EntrySubjects.Profile profile) {}

    private final OwnSecurityMapper mapper;
    private final OwnMinecraftIdentities minecraft;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursors;
    private final String issuer;
    private final BrowserLoginAuthority browser;

    public OwnSecurityService(
            OwnSecurityMapper mapper,
            OwnMinecraftIdentities minecraft,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursors,
            String issuer) {
        this.mapper = mapper;
        this.minecraft = minecraft;
        this.entry = entry;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.cursors = cursors;
        this.issuer = issuer;
        this.browser = new BrowserLoginAuthority(entry, sessions, access, issuer);
    }

    /** An opaque management reference is only a precondition, never a login credential. */
    public void requireBrowserReference(EntryActor actor, UUID expected) {
        if (expected == null) return;
        if (!expected.equals(browserReference(actor)))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    public UUID browserReference(EntryActor actor) {
        var row = mapper.browser(actor.login().loginId());
        if (row == null || !row.state().equals("ACTIVE"))
            throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
        return row.sessionRef();
    }

    public Browsers browsers(EntryActor actor, Integer requested, String cursor) {
        int limit = limit(requested);
        return withOwnAuthority(
                actor,
                "session.self.manage",
                context -> {
                    var binding = binding(context, "BROWSER_SESSIONS", "CREATED_DESC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant observed = now();
                    var current = mapper.browser(context.login().loginId());
                    if (current == null || !current.state().equals("ACTIVE"))
                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                    var rows =
                            mapper.browsers(
                                    issuer,
                                    actor.subject(),
                                    context.login().processGeneration(),
                                    context.login().loginId(),
                                    observed,
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        last.createdAt().toString(),
                                        last.sessionRef());
                    }
                    for (var row : rows) {
                        time.before(row.idleExpiresAt());
                        time.before(row.absoluteExpiresAt());
                    }
                    time.before(current.idleExpiresAt());
                    time.before(current.absoluteExpiresAt());
                    return new Browsers(
                            observed,
                            browser(current, true),
                            rows.stream().map(row -> browser(row, false)).toList(),
                            next);
                });
    }

    public Identities identities(EntryActor actor, Integer requested, String cursor) {
        int limit = limit(requested);
        return withOwnAuthority(
                actor,
                "minecraft.identity_link.self.manage",
                context -> {
                    var binding = binding(context, "MC_IDENTITIES", "CREATED_DESC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            minecraft.bindings(
                                    context.principal().id(),
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursors.next(
                                        binding, page, last.linkedAt().toString(), last.linkRef());
                    }
                    return new Identities(
                            now(),
                            new Account(
                                    "ALLOWED",
                                    context.profile().member() ? "MEMBER" : "VISITOR",
                                    "ACTIVE"),
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Identity(
                                                            row.mode(),
                                                            row.identityUuid(),
                                                            row.linkedAt(),
                                                            row.linkRef(),
                                                            row.gameName(),
                                                            row.defaultDisplay(),
                                                            row.lastObservedAt(),
                                                            row.playtimeSeconds()))
                                    .toList(),
                            next);
                });
    }

    public List<OwnMinecraftIdentities.DisplayBinding> workspaceIdentities(EntryActor actor) {
        return withOwnAuthority(
                actor,
                "minecraft.identity_link.self.manage",
                context -> minecraft.workspaceBindings(context.principal().id()));
    }

    public void chooseMinecraftDefault(EntryActor actor, UUID linkRef) {
        withOwnAuthority(
                actor,
                "minecraft.identity_link.self.manage",
                context -> {
                    if (!minecraft.chooseDefault(context.principal().id(), linkRef))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return null;
                });
    }

    public EndResult end(
            EntryActor actor,
            UUID reference,
            long expected,
            boolean confirmed,
            String key,
            String requestId) {
        if (reference == null
                || expected < 0
                || !confirmed
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (!issuer.equals(actor.issuer())) throw new SsoStateUnavailableException();
        var observed = actor.login().independentEpoch() == null ? observe(actor) : null;
        java.util.function.Supplier<EndResult> command =
                () ->
                        sessions.withCurrentManagedSessions(
                                actor.login(),
                                () ->
                                        mapper.target(
                                                reference,
                                                issuer,
                                                actor.subject(),
                                                actor.login().processGeneration()),
                                (caller, targetRow) -> {
                                    UUID target = targetRow == null ? null : targetRow.loginId();
                                    Context context =
                                            authority(
                                                    actor, caller, observed, "session.self.manage");
                                    if (!mapper.lock(
                                            "browser-end-key:"
                                                    + context.principal().id()
                                                    + ":"
                                                    + key)) unavailable();
                                    var old = mapper.receipt(context.principal().id(), key);
                                    if (old != null) {
                                        if (old.payload() == null
                                                || !now().isBefore(old.expiresAt()))
                                            throw new ApiException(
                                                    ApiErrorCode.IDEMPOTENCY_CONFLICT);
                                        String[] fields = old.payload().split("\\|", -1);
                                        if (fields.length != 4
                                                || !fields[0].equals(reference.toString())
                                                || !fields[1].equals(Long.toString(expected)))
                                            throw new ApiException(
                                                    ApiErrorCode.IDEMPOTENCY_CONFLICT);
                                        var receipt =
                                                new Ended(
                                                        reference,
                                                        target != null
                                                                && target.equals(caller.loginId()),
                                                        fields[2],
                                                        Instant.parse(fields[3]),
                                                        true,
                                                        "ENDED",
                                                        "NOT_ASSERTED");
                                        authority(actor, caller, observed, "session.self.manage");
                                        return new EndResult(receipt, target);
                                    }
                                    if (targetRow == null)
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var row = mapper.browser(targetRow.loginId());
                                    if (row == null)
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    if (row.revision() != expected)
                                        throw new ApiException(
                                                ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                                    Instant at = now();
                                    if (!row.state().equals("ACTIVE")
                                            || !at.isBefore(row.idleExpiresAt())
                                            || !at.isBefore(row.absoluteExpiresAt()))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    boolean current = targetRow.loginId().equals(caller.loginId());
                                    sessions.finishManaged(targetRow);
                                    var ended = mapper.browser(targetRow.loginId());
                                    if (ended == null
                                            || !ended.state().equals("ENDED")
                                            || ended.revision() != expected + 1
                                            || ended.endedAt() == null) unavailable();
                                    var result =
                                            new Ended(
                                                    reference,
                                                    current,
                                                    Long.toString(ended.revision()),
                                                    ended.endedAt(),
                                                    false,
                                                    "ENDED",
                                                    "NOT_ASSERTED");
                                    UUID receipt = BusinessIds.at(at);
                                    require(
                                            entry.audit(
                                                    new PlatformJournal.Audit(
                                                            BusinessIds.at(at),
                                                            issuer,
                                                            actor.subject(),
                                                            "BROWSER_SESSION_ENDED",
                                                            reference,
                                                            "SUCCEEDED",
                                                            "EXPLICIT_OWN_SESSION_END",
                                                            null,
                                                            null,
                                                            requestId,
                                                            at,
                                                            at.plusSeconds(90L * 86400))));
                                    String payload =
                                            reference
                                                    + "|"
                                                    + expected
                                                    + "|"
                                                    + result.revision()
                                                    + "|"
                                                    + result.endedAt();
                                    require(
                                            mapper.receiptInsert(
                                                    receipt,
                                                    context.principal().id(),
                                                    key,
                                                    payload,
                                                    at,
                                                    at.plusSeconds(86400)));
                                    if (!current)
                                        authority(actor, caller, observed, "session.self.manage");
                                    else finalAuthority(actor, observed, "session.self.manage");
                                    return new EndResult(result, targetRow.loginId());
                                });
        return observed == null ? command.get() : access.withCurrent(observed, command);
    }

    private <T> T withOwnAuthority(EntryActor actor, String capability, Function<Context, T> work) {
        java.util.function.BiFunction<LoginFacts, Instant, T> operation =
                (login, deadline) -> {
                    var context = authority(actor, login, null, capability);
                    T result = work.apply(context);
                    authority(actor, login, null, capability);
                    return result;
                };
        return capability.equals("session.self.manage")
                ? browser.ordinary(actor, operation)
                : browser.qualified(actor, operation);
    }

    private SsoAccessObservation observe(EntryActor actor) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return observed;
    }

    private Context authority(
            EntryActor actor, LoginFacts login, SsoAccessObservation observed, String capability) {
        if (!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        if (observed != null
                && entry.pinLoginEpoch(
                                login.loginId(),
                                login.processGeneration(),
                                observed.state().stateEpoch())
                        != 1) throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
        if (!entry.shareGate()) unavailable();
        var principal = entry.findPrincipal(issuer, actor.subject());
        var profile = principal == null ? null : entry.profile(principal.id());
        PlatformAuthority.require(capability, principal, profile, false);
        if (observed != null) time.before(observed.validUntil());
        return new Context(login, principal, profile);
    }

    private void finalAuthority(
            EntryActor actor, SsoAccessObservation observed, String capability) {
        if (!entry.shareGate()) unavailable();
        var principal = entry.findPrincipal(issuer, actor.subject());
        var profile = principal == null ? null : entry.profile(principal.id());
        PlatformAuthority.require(capability, principal, profile, false);
        if (observed != null) time.before(observed.validUntil());
    }

    private ProtectedCursor.Context binding(
            Context context, String purpose, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                context.principal().id(),
                context.login().loginId(),
                context.login().processGeneration(),
                "SELF",
                "",
                order,
                limit);
    }

    private static Instant lastTime(ProtectedCursor.Page page) {
        try {
            return page.lastTime() == null ? null : Instant.parse(page.lastTime());
        } catch (DateTimeException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static Browser browser(OwnSecurityMapper.Browser row, boolean current) {
        return new Browser(
                row.sessionRef(),
                current,
                row.persistent(),
                Long.toString(row.revision()),
                row.createdAt(),
                row.idleExpiresAt(),
                row.absoluteExpiresAt());
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static int limit(Integer value) {
        int limit = value == null ? 20 : value;
        if (limit < 1 || limit > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return limit;
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
