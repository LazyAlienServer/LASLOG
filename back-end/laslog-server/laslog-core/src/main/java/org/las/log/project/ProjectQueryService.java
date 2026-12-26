package org.las.log.project;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Current owning-transaction project reads; a returned capability projection is never a permit. */
public final class ProjectQueryService {
    public record Summary(
            UUID projectId,
            String name,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String summary,
            String lifecycle,
            String visibility,
            Instant createdAt,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String projectType,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String businessStatus) {}

    public record Suspension(boolean imposed, Instant until) {}

    public record Governance(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String lifecycle,
            String visibility,
            boolean visitorAdmission,
            Suspension suspension,
            String archiveReason) {}

    public record Authority(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String relationship,
            boolean readable,
            boolean mutable,
            boolean memberManage,
            boolean owner,
            boolean platformReview,
            boolean profileUpdate,
            boolean classificationAvailable,
            boolean businessStatusManage) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    public record Creation(boolean member, boolean creationSuspended, Instant restrictionUntil) {}

    private record Context(EntryActor actor, Facts caller, UUID generation) {}

    private record Access(
            ProjectMapper.Row row,
            boolean owner,
            boolean member,
            boolean administrator,
            boolean platform,
            boolean memberManage,
            boolean suspended,
            boolean profileUpdate,
            boolean businessStatusManager) {}

    private final ProjectMapper mapper;
    private final BrowserGate entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;

    public ProjectQueryService(
            ProjectMapper mapper,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer) {
        this.mapper = mapper;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    public long governanceCount(EntryActor actor) {
        return browser(
                actor,
                c -> {
                    if (!platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return mapper.governanceCount();
                });
    }

    public Page<Summary> list(
            EntryActor actor, String relationship, Integer requested, String token) {
        return list(actor, relationship, null, null, requested, token);
    }

    public Page<Summary> list(
            EntryActor actor,
            String relationship,
            String type,
            String status,
            Integer requested,
            String token) {
        String selected = relationship == null ? "READABLE" : relationship;
        if (!switch (selected) {
            case "READABLE", "MANAGEABLE", "MINE" -> true;
            default -> false;
        }) invalid();
        if (!validFilter(type, ProjectProfileService.TYPES)
                || !validFilter(status, ProjectProfileService.STATUSES)) invalid();
        String filter =
                type == null && status == null
                        ? selected
                        : selected
                                + "|"
                                + (type == null ? "" : type)
                                + "|"
                                + (status == null ? "" : status);
        int limit = limit(requested);
        return browse(
                actor,
                c -> {
                    var binding =
                            binding(c, "PROJECT_LIST", "PROJECTS", filter, "CREATED_DESC", limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.list(
                                    c.caller().id(),
                                    c.caller().member(),
                                    platform(c),
                                    selected,
                                    type,
                                    status,
                                    now(),
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    Instant until = null;
                    for (var snapshot : rows) {
                        if (!snapshot.readable()) unavailable();
                        if (snapshot.authorityUntil() != null
                                && (until == null || snapshot.authorityUntil().isBefore(until)))
                            until = snapshot.authorityUntil();
                    }
                    if (until != null) time.before(until);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast().project();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.createdAt().toString(),
                                        last.projectId());
                    }
                    var output = new ArrayList<Summary>(rows.size());
                    for (var snapshot : rows) {
                        var row = snapshot.project();
                        output.add(
                                new Summary(
                                        row.projectId(),
                                        row.name(),
                                        row.summary(),
                                        row.lifecycle(),
                                        row.visibility(),
                                        row.createdAt(),
                                        row.projectType(),
                                        row.businessStatus()));
                    }
                    return new Page<>(List.copyOf(output), next);
                });
    }

    public Governance governance(EntryActor actor, UUID project) {
        return browser(
                actor,
                c -> {
                    var current = resolve(c, project);
                    if (!current.owner() && !current.administrator() && !current.platform())
                        missing();
                    var p = current.row();
                    return new Governance(
                            p.projectId(),
                            Long.toString(p.managementVersion()),
                            Long.toString(p.ownerSetVersion()),
                            p.lifecycle(),
                            p.visibility(),
                            p.visitorAdmission(),
                            new Suspension(p.suspensionImposed(), p.suspensionUntil()),
                            p.archiveReason());
                });
    }

    public Authority authority(EntryActor actor, UUID project) {
        return browse(
                actor,
                c -> {
                    var p = resolve(c, project);
                    boolean mutable = p.row().lifecycle().equals("ACTIVE") && !p.suspended();
                    boolean stateMutable = mutable && !p.row().deletionExecuting();
                    String relationship =
                            p.owner()
                                    ? "OWNER"
                                    : p.administrator()
                                            ? "ADMINISTRATOR"
                                            : p.member()
                                                    ? "MEMBER"
                                                    : p.platform() ? "PLATFORM_REVIEW" : "READER";
                    return new Authority(
                            project,
                            Long.toString(p.row().managementVersion()),
                            Long.toString(p.row().ownerSetVersion()),
                            relationship,
                            true,
                            mutable,
                            p.memberManage(),
                            p.owner(),
                            p.platform(),
                            p.profileUpdate(),
                            stateMutable
                                    && p.owner()
                                    && p.member()
                                    && p.row().projectType() == null,
                            stateMutable && p.businessStatusManager());
                });
    }

    public Page<ProjectMember> members(
            EntryActor actor, UUID project, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                c -> {
                    var current = resolve(c, project);
                    if (!current.memberManage() && !current.platform()) missing();
                    if (current.suspended() && !current.owner() && !current.platform()) missing();
                    var binding =
                            binding(
                                    c,
                                    "PROJECT_MEMBERS",
                                    "PROJECT:" + project,
                                    "",
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows = mapper.members(project, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursor.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    resolve(c, project);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    private Access resolve(Context c, UUID id) {
        var snapshot = mapper.access(id, c.caller().id(), c.caller().member(), platform(c), now());
        if (snapshot == null || !snapshot.readable()) missing();
        if (snapshot.authorityUntil() != null) time.before(snapshot.authorityUntil());
        return new Access(
                snapshot.project(),
                snapshot.owner(),
                snapshot.member(),
                snapshot.administrator(),
                platform(c),
                snapshot.memberManage(),
                snapshot.suspended(),
                snapshot.profileUpdate(),
                snapshot.businessStatusManager());
    }

    private <T> T browser(EntryActor actor, Function<Context, T> work) {
        return loginAuthority.qualified(
                actor,
                (login, deadline) -> authorized(actor, login.processGeneration(), deadline, work));
    }

    private <T> T browse(EntryActor actor, Function<Context, T> work) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                login.processGeneration(),
                                deadline,
                                c -> {
                                    if (platform(c))
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    return work.apply(c);
                                }));
    }

    private <T> T authorized(
            EntryActor actor, UUID generation, Instant deadline, Function<Context, T> work) {
        if (!entry.shareGate()) unavailable();
        var caller = facts.own(issuer, actor.subject());
        usable(caller);
        facts.shareProfiles(List.of(caller.id()));
        caller = facts.ownWithReadiness(issuer, actor.subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
        T value = work.apply(new Context(actor, caller, generation));
        var current = facts.own(issuer, actor.subject());
        usable(current);
        time.before(deadline);
        return value;
    }

    private ProtectedCursor.Context binding(
            Context c, String purpose, String scope, String filter, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                scope,
                filter,
                order,
                limit);
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static Instant lastTime(ProtectedCursor.Page p) {
        try {
            return p.lastTime() == null ? null : Instant.parse(p.lastTime());
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static boolean validFilter(String value, Set<String> options) {
        return value == null || value.equals("UNCLASSIFIED") || options.contains(value);
    }

    private static int limit(Integer n) {
        int value = n == null ? 20 : n;
        if (value < 1 || value > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
    }

    private static void usable(Facts p) {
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

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
