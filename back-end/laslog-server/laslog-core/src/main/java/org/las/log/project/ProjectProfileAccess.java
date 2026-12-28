package org.las.log.project;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Caller locks and resource scope shared by project profile and completion operations. */
final class ProjectProfileAccess {
    record Context(EntryActor actor, Facts caller, Instant deadline) {}

    private final ProjectProfileMapper profiles;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final String issuer;

    ProjectProfileAccess(
            ProjectProfileMapper profiles,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.profiles = profiles;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.issuer = issuer;
    }

    <T> T review(EntryActor actor, BiFunction<Context, Boolean, T> work) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(actor, false, deadline, c -> work.apply(c, qualified)));
    }

    <T> T qualifiedRead(EntryActor actor, Function<Context, T> work) {
        return loginAuthority.qualified(
                actor, (login, deadline) -> authorized(actor, false, deadline, work));
    }

    ProjectMapper.Access scope(Context c, UUID project, boolean inherited) {
        return projects.access(project, c.caller().id(), c.caller().member(), inherited, now());
    }

    ProjectMapper.Access stateScope(Context c, UUID project, boolean classification) {
        var scope = scope(c, project, false);
        if (scope == null
                || !scope.member()
                || (classification ? !scope.owner() : !scope.businessStatusManager())) missing();
        if (profiles.suppressed(project)) missing();
        if (!scope.project().lifecycle().equals("ACTIVE")
                || scope.suspended()
                || scope.project().deletionExecuting())
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        if (!scope.owner()) deadline(scope);
        return scope;
    }

    ProjectMapper.Access readable(Context c, UUID project, boolean inherited) {
        var scope = scope(c, project, inherited);
        if (scope == null || !scope.readable()) missing();
        deadline(scope);
        return scope;
    }

    void deadline(ProjectMapper.Access scope) {
        if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
    }

    <T> T write(EntryActor actor, boolean governance, Function<Context, T> work) {
        return governance
                ? loginAuthority.qualified(
                        actor, (login, deadline) -> authorized(actor, true, deadline, work))
                : loginAuthority.ordinary(
                        actor, (login, deadline) -> authorized(actor, true, deadline, work));
    }

    private <T> T authorized(
            EntryActor actor, boolean write, Instant deadline, Function<Context, T> work) {
        if (!(write ? entry.exclusiveGate() : entry.shareGate())) unavailable();
        var caller = facts.own(issuer, actor.subject());
        usable(caller);
        facts.shareProfiles(List.of(caller.id()));
        caller = facts.ownWithReadiness(issuer, actor.subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
        T result = work.apply(new Context(actor, caller, deadline));
        var current = facts.own(issuer, actor.subject());
        usable(current);
        time.before(deadline);
        return result;
    }

    static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static void usable(Facts f) {
        if (f == null || !f.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (f.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (f.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
