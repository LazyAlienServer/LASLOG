package org.las.log.project;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Browser pinning and project scope for the progress and task use cases. */
final class ProjectTaskAccess {
    record Caller(EntryActor actor, Facts facts, UUID generation, Instant deadline) {
        UUID id() {
            return facts.id();
        }
    }

    private final PlatformMutation platform;
    private final ProjectAuthority authority;
    private final AuthorizationSubjects subjects;
    private final ProjectTaskMapper tasks;
    private final BrowserLoginAuthority login;
    private final TimeAuthority time;

    ProjectTaskAccess(
            PlatformMutation platform,
            ProjectAuthority authority,
            AuthorizationSubjects subjects,
            ProjectTaskMapper tasks,
            SessionTokenCustody sessions,
            SsoAccessObservationService sso,
            TimeAuthority time,
            String issuer) {
        this.platform = platform;
        this.authority = authority;
        this.subjects = subjects;
        this.tasks = tasks;
        this.login = new BrowserLoginAuthority(platform, sessions, sso, issuer);
        this.time = time;
    }

    <T> T run(EntryActor actor, boolean write, Function<Caller, T> work) {
        return run(actor, write, true, work);
    }

    <T> T runAudience(EntryActor actor, boolean write, Function<Caller, T> work) {
        return run(actor, write, false, work);
    }

    private <T> T run(
            EntryActor actor, boolean write, boolean fullMember, Function<Caller, T> work) {
        return login.qualified(
                actor,
                (login, deadline) -> {
                    if (!(write ? platform.exclusiveGate() : platform.shareGate())) unavailable();
                    var current = subjects.own(actor.issuer(), actor.subject());
                    usable(current, fullMember);
                    if (!subjects.shareProfiles(List.of(current.id()))
                            .equals(List.of(current.id()))) missing();
                    var caller = subjects.ownWithReadiness(actor.issuer(), actor.subject());
                    usable(caller, fullMember);
                    PeopleAdmission.requireCaller(Boolean.TRUE.equals(caller.ready()));
                    T result =
                            work.apply(
                                    new Caller(actor, caller, login.processGeneration(), deadline));
                    var finalFacts = subjects.own(actor.issuer(), actor.subject());
                    usable(finalFacts, fullMember);
                    if (!caller.sameAuthorization(finalFacts))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    time.before(deadline);
                    return result;
                });
    }

    static boolean mayEdit(boolean manager, UUID creator, UUID caller) {
        return manager || creator.equals(caller);
    }

    static boolean mayExecute(boolean manager, boolean assigned) {
        return manager || assigned;
    }

    static boolean assigned(ProjectTaskQueries.TaskRepresentation representation, UUID actor) {
        return representation.assignments().stream()
                .anyMatch(a -> a.current() && a.principalId().equals(actor));
    }

    ProjectAuthority.ScopeProof read(Caller caller, UUID project, boolean member) {
        var proof = authority.requireRead(caller.facts(), project, false);
        if (member && !proof.access().member()) missing();
        typed(proof, project);
        return proof;
    }

    void finishRead(Caller caller, ProjectAuthority.ScopeProof proof) {
        authority.recheckRead(caller.facts(), proof);
    }

    ProjectAuthority.ScopeProof write(Caller caller, UUID project) {
        var proof = authority.requireMember(caller.facts(), project);
        typed(proof, project);
        return proof;
    }

    void finishWrite(Caller caller, ProjectAuthority.ScopeProof proof) {
        authority.recheckMember(caller.facts(), proof);
    }

    boolean canWrite(ProjectAuthority.ScopeProof proof) {
        var scope = proof.access();
        return scope.member() && !scope.suspended() && scope.project().lifecycle().equals("ACTIVE");
    }

    UUID assignmentTarget(UUID project, UUID principal) {
        var membership = tasks.eligibleMembership(project, principal);
        if (membership == null) missing();
        return membership;
    }

    Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    void before(Instant deadline) {
        time.before(deadline);
    }

    private void typed(ProjectAuthority.ScopeProof proof, UUID project) {
        if (proof.access().project().projectType() == null
                || proof.access().project().deletionExecuting()
                || tasks.suppressed(project)) missing();
    }

    private static void usable(Facts facts, boolean fullMember) {
        if (facts == null || !facts.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (facts.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (facts.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (fullMember && !facts.member()) missing();
    }

    static void require(int count) {
        if (count != 1) unavailable();
    }

    static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
