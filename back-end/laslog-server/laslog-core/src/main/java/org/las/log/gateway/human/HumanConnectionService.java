package org.las.log.gateway.human;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.platform.visitor.VisitorCapability;
import org.las.log.platform.visitor.VisitorResourceRegistry;
import org.las.log.server.ServerAuthority;
import org.las.log.time.TimeAuthority;

public final class HumanConnectionService {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Connection(
            UUID connectionId,
            String mode,
            UUID minecraftUuid,
            String exactName,
            String state,
            String stateVersion,
            Instant createdAt,
            Instant confirmedAt,
            Instant expiresAt,
            @JsonInclude(JsonInclude.Include.ALWAYS) Instant endedAt,
            String physicalState,
            @JsonInclude(JsonInclude.Include.ALWAYS) Instant physicalClosedAt,
            UUID serverId,
            Instant lastAllowedAt) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private record Context(EntryActor actor, AuthorizationSubjects.Facts caller, UUID generation) {}

    private final HumanConnectionMapper mapper;
    private final EntrySubjects.Browser entry;
    private final AuthorizationSubjects facts;
    private final ServerAuthority authority;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;
    private final VisitorResourceRegistry visitorResources;

    public HumanConnectionService(
            HumanConnectionMapper mapper,
            EntrySubjects.Browser entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer,
            VisitorResourceRegistry visitorResources) {
        this.mapper = mapper;
        this.entry = entry;
        this.facts = facts;
        this.authority = authority;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
        this.visitorResources = visitorResources;
    }

    public Page<Connection> list(EntryActor actor, UUID server, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                server != null,
                context -> {
                    var proof = server == null ? null : server(context, server, false);
                    if (server == null) self(context);
                    var binding =
                            binding(
                                    context,
                                    server == null ? "SELF_CONNECTIONS" : "SERVER_CONNECTIONS",
                                    server,
                                    "CREATED_DESC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.list(
                                    server == null ? context.caller().id() : null,
                                    server,
                                    now(),
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.createdAt().toString(),
                                        last.connectionId());
                    }
                    var result =
                            new Page<>(rows.stream().map(row -> view(row, server)).toList(), next);
                    if (server != null) recheck(context, server, false, proof);
                    return result;
                });
    }

    public Connection detail(EntryActor actor, UUID server, UUID id) {
        return browser(
                actor,
                server != null,
                context -> {
                    var proof = server == null ? null : server(context, server, false);
                    if (server == null) self(context);
                    var row =
                            mapper.detail(
                                    server == null ? context.caller().id() : null,
                                    server,
                                    id,
                                    now());
                    if (row == null) missing();
                    var result = view(row, server);
                    if (server != null) recheck(context, server, false, proof);
                    return result;
                });
    }

    public Page<HumanConnectionMapper.Principal> principals(
            EntryActor actor, UUID server, Integer requested, String token, String q) {
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = limit(requested);
        return browser(
                actor,
                true,
                context -> {
                    var proof = server(context, server, true);
                    var binding =
                            new ProtectedCursor.Context(
                                    "ENTITLEMENT_TARGETS",
                                    context.caller().id(),
                                    context.actor().login().loginId(),
                                    context.generation(),
                                    "SERVER:" + server,
                                    search.filter(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.principals(
                                    issuer,
                                    server,
                                    now(),
                                    visitorResources.available(
                                            VisitorCapability.SERVER_ACCESS_QUALIFY),
                                    search,
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursor.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    recheck(context, server, true, proof);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    private <T> T browser(EntryActor actor, boolean ordinary, Function<Context, T> work) {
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
                                    if (!issuer.equals(login.issuer())
                                            || !actor.subject().equals(login.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!entry.shareGate()) unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller =
                                            ordinary
                                                    ? facts.ownWithReadiness(
                                                            issuer, actor.subject())
                                                    : facts.own(issuer, actor.subject());
                                    usable(caller);
                                    if (ordinary)
                                        org.las.log.authorization.PeopleAdmission.requireCaller(
                                                Boolean.TRUE.equals(caller.ready()));
                                    var context =
                                            new Context(actor, caller, login.processGeneration());
                                    T result = work.apply(context);
                                    usable(facts.own(issuer, actor.subject()));
                                    time.before(observed.validUntil());
                                    return result;
                                }));
    }

    private void self(Context c) {
        var p = entry.findPrincipal(issuer, c.actor().subject());
        PlatformAuthority.require("session.self.manage", p, entry.profile(c.caller().id()), false);
    }

    private DomainAuthority.Proof server(Context c, UUID id, boolean picker) {
        var proof = authority.resolve(c.caller(), request(id, picker));
        if (!proof.candidate()) missing();
        if (proof.until() != null) time.before(proof.until());
        return proof;
    }

    private void recheck(Context c, UUID id, boolean picker, DomainAuthority.Proof proof) {
        var current = server(c, id, picker);
        if (!proof.equals(current)) missing();
    }

    private static AuthorizationRequest request(UUID id, boolean picker) {
        return new AuthorizationRequest(
                picker ? "server.whitelist_entitlement.grant" : "server.session.read",
                "SERVER",
                id);
    }

    private ProtectedCursor.Context binding(
            Context c, String purpose, UUID server, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                server == null ? "SELF" : "SERVER:" + server,
                "",
                order,
                limit);
    }

    private Connection view(HumanConnectionMapper.Row row, UUID server) {
        if (row.confirmedAt().isAfter(now()) || row.createdAt().isAfter(now())) unavailable();
        if (row.privateUntil() != null) time.before(row.privateUntil());
        return new Connection(
                row.connectionId(),
                row.mode(),
                row.minecraftUuid(),
                row.exactName(),
                row.state(),
                Long.toString(row.stateVersion()),
                row.createdAt(),
                row.confirmedAt(),
                row.expiresAt(),
                row.endedAt(),
                row.physicalClosedAt() == null ? "UNKNOWN" : "PHYSICAL_CLOSED",
                row.physicalClosedAt(),
                server,
                server == null ? null : row.lastAllowedAt());
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant lastTime(ProtectedCursor.Page page) {
        try {
            return page.lastTime() == null ? null : Instant.parse(page.lastTime());
        } catch (DateTimeException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static int limit(Integer value) {
        int n = value == null ? 20 : value;
        if (n < 1 || n > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return n;
    }

    private static void usable(AuthorizationSubjects.Facts p) {
        if (p == null || !p.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (p.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (p.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
