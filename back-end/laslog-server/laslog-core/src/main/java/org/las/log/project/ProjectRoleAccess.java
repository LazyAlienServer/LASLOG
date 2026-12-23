package org.las.log.project;

import java.sql.SQLException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

/** Transaction and resource checks for ordinary role operations, not platform intervention. */
final class ProjectRoleAccess {
    record Context(EntryActor actor, Facts caller, UUID generation) {}

    record Target(Facts facts, SsoAccessObservation observation) {}

    private final ProjectRoleMapper roles;
    private final ProjectMapper projects;
    private final ProjectMembershipMapper memberships;
    private final BrowserGate entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    ProjectRoleAccess(
            ProjectRoleMapper roles,
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.roles = roles;
        this.projects = projects;
        this.memberships = memberships;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    <T> T read(EntryActor actor, Function<Context, T> work) {
        return browser(actor, List.of(), false, work);
    }

    <T> T command(
            EntryActor actor,
            List<SsoAccessObservation> observations,
            boolean exclusive,
            Function<Context, T> work) {
        try {
            // The SSO guard owns the transaction; failures can occur after the work returns.
            return browser(actor, observations, exclusive, work);
        } catch (CannotCreateTransactionException failure) {
            if (failure.getCause() instanceof SQLException) {
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
            throw failure;
        } catch (TransactionSystemException failure) {
            if (failure.getApplicationException() instanceof RuntimeException original) {
                throw original;
            }
            if (failure.getOriginalException() instanceof SQLException) {
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
            throw failure;
        }
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> extra,
            boolean exclusive,
            Function<Context, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var observations = new ArrayList<>(extra);
        observations.add(observed);
        return access.withCurrentAll(
                observations,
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
                                    if (!(exclusive ? entry.exclusiveGate() : entry.shareGate()))
                                        unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    usable(caller);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T value =
                                            work.apply(
                                                    new Context(
                                                            actor,
                                                            caller,
                                                            login.processGeneration()));
                                    var current = facts.own(issuer, actor.subject());
                                    usable(current);
                                    for (var observation : observations)
                                        time.before(observation.validUntil());
                                    return value;
                                }));
    }

    ProjectMapper.Access authorize(Context c, UUID project, boolean ownerOnly, boolean mutation) {
        var scope =
                projects.access(project, c.caller().id(), c.caller().member(), platform(c), now());
        if (scope == null || !scope.readable() || !c.caller().member()) missing();
        if (!mutation && platform(c)) return scope;
        if (!scope.owner()) {
            if (ownerOnly || !roles.delegated(project, c.caller().id(), now())) missing();
            if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
        }
        if (mutation
                && (memberships.executing(project)
                        || scope.suspended()
                        || !scope.project().lifecycle().equals("ACTIVE")))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        return scope;
    }

    void assignmentAudience(
            Context c,
            ProjectMapper.Access scope,
            ProjectRoleMapper.Assignment row,
            boolean administrator) {
        if (!scope.owner() && !platform(c))
            assignmentTarget(c, scope, row.principalId(), row.roleId(), administrator);
    }

    void assignmentTarget(
            Context c,
            ProjectMapper.Access scope,
            UUID principal,
            UUID role,
            boolean administrator) {
        if (!administrator) {
            var definition = role(scope.project().projectId(), role);
            if (!scope.owner() && (definition.retired() || !definition.administratorAssignable()))
                missing();
            if (definition.retired()) conflict();
        }
        if (!scope.owner()
                && (administrator
                        || c.caller().id().equals(principal)
                        || roles.privileged(scope.project().projectId(), principal, now())))
            missing();
    }

    Target target(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID principal,
            UUID role,
            UUID assignmentId) {
        var known =
                command(
                        actor,
                        List.of(),
                        false,
                        c -> {
                            var scope = authorize(c, project, administrator, true);
                            if (assignmentId != null) {
                                var row = assignment(project, assignmentId, administrator);
                                if (!row.principalId().equals(principal)
                                        || !Objects.equals(row.roleId(), role)) missing();
                            }
                            assignmentTarget(c, scope, principal, role, administrator);
                            var row = facts.target(principal);
                            if (row == null || !row.entered() || !issuer.equals(row.issuer()))
                                missing();
                            return row;
                        });
        var observed = access.current(known.subject());
        if (!issuer.equals(observed.issuer())) throw new SsoStateUnavailableException();
        return new Target(known, observed);
    }

    void eligible(Target target, UUID project) {
        facts.shareProfiles(List.of(target.facts().id()));
        var current = facts.targetWithReadiness(target.facts().id());
        if (current == null
                || !current.entered()
                || !current.member()
                || current.terminal()
                || current.suspended()
                || !issuer.equals(current.issuer())
                || !target.facts().subject().equals(current.subject())
                || target.observation().state().decision() != SsoAccessState.Decision.ALLOWED
                || !roles.member(project, current.id())) conflict();
        org.las.log.authorization.PeopleAdmission.requireTarget(
                Boolean.TRUE.equals(current.ready()));
        time.before(target.observation().validUntil());
    }

    ProjectRoleMapper.Role role(UUID project, UUID id) {
        var row = roles.role(project, id);
        if (row == null) missing();
        return row;
    }

    ProjectRoleMapper.Assignment assignment(UUID project, UUID id, boolean administrator) {
        var row = roles.assignment(project, id, administrator);
        if (row == null) missing();
        return row;
    }

    static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    Instant now() {
        return precision(time.instant());
    }

    private static void usable(Facts row) {
        if (row == null || !row.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (row.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (row.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
