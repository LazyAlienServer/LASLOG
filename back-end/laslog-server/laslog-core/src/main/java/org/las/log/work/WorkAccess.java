package org.las.log.work;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.AvatarBudget;
import org.las.log.time.TimeAuthority;

/** Owns short, current-identity transactions, never file I/O. */
public final class WorkAccess {
    public record Context(
            EntryActor actor, Facts caller, TimeAuthority.Proof proof, Instant deadline) {}

    private final BrowserGate entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final BrowserLoginAuthority browser;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public WorkAccess(
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
        this.browser = new BrowserLoginAuthority(entry, sessions, access, issuer);
    }

    public <T> T withCaller(
            EntryActor actor,
            List<SsoAccessObservation> additional,
            Function<Context, T> operation) {
        return withCaller(actor, additional, true, null, operation);
    }

    public <T> T withUnreadyCaller(EntryActor actor, Function<Context, T> operation) {
        return withCaller(actor, List.of(), false, null, operation);
    }

    public <T> T withCaller(
            EntryActor actor, boolean requireReady, Function<Context, T> operation) {
        return withCaller(actor, List.of(), requireReady, null, operation);
    }

    <T> T withCaller(
            EntryActor actor,
            List<SsoAccessObservation> additional,
            boolean requireReady,
            Function<Context, T> operation) {
        return withCaller(actor, additional, requireReady, null, operation);
    }

    public <T> T withAvatarCaller(
            EntryActor actor, AvatarBudget.Lease lease, Function<Context, T> operation) {
        return withCaller(actor, List.of(), true, lease, operation);
    }

    /** Ordinary content work; any explicit intervention retains actor SSO qualification. */
    public <T> T withContentCaller(
            EntryActor actor,
            org.las.log.project.ProjectAuthority.InterventionContext intervention,
            Function<Context, T> operation) {
        return intervention == null
                ? withOrdinaryCaller(actor, true, operation)
                : withCaller(actor, List.of(), operation);
    }

    public <T> T withOrdinaryCaller(
            EntryActor actor, boolean requireReady, Function<Context, T> operation) {
        return browser.ordinary(
                actor,
                (login, deadline) ->
                        authorized(actor, login, List.of(), requireReady, deadline, operation));
    }

    /** Mixed-audience read paths may use platform review; qualify before using that authority. */
    public <T> T withContentReader(
            EntryActor actor, boolean requireReady, Function<Context, T> operation) {
        return browser.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                login,
                                List.of(),
                                requireReady,
                                deadline,
                                c -> {
                                    if (platform(c))
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    return operation.apply(c);
                                }));
    }

    private <T> T withCaller(
            EntryActor actor,
            List<SsoAccessObservation> additional,
            boolean requireReady,
            AvatarBudget.Lease lease,
            Function<Context, T> operation) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var observations = new ArrayList<SsoAccessObservation>();
        observations.add(observed);
        observations.addAll(List.copyOf(additional));
        return lease == null
                ? inTransaction(actor, observed, observations, requireReady, operation)
                : lease.database(
                        () ->
                                inTransaction(
                                        actor, observed, observations, requireReady, operation));
    }

    private <T> T inTransaction(
            EntryActor actor,
            SsoAccessObservation observed,
            List<SsoAccessObservation> observations,
            boolean requireReady,
            Function<Context, T> operation) {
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
                                    Instant deadline =
                                            observations.stream()
                                                    .map(SsoAccessObservation::validUntil)
                                                    .min(Comparator.naturalOrder())
                                                    .orElseThrow();
                                    return authorized(
                                            actor,
                                            login,
                                            observations,
                                            requireReady,
                                            deadline,
                                            operation);
                                }));
    }

    private <T> T authorized(
            EntryActor actor,
            LoginFacts login,
            List<SsoAccessObservation> observations,
            boolean requireReady,
            Instant deadline,
            Function<Context, T> operation) {
        if (!entry.shareGate()) unavailable();
        Facts initial = facts.own(issuer, actor.subject());
        usable(initial);
        List<UUID> ids;
        if (observations.isEmpty()) ids = List.of(initial.id());
        else {
            var subjects = new TreeSet<UUID>();
            subjects.add(initial.id());
            for (var other : observations) {
                var known = facts.own(issuer, other.subject());
                if (known != null) subjects.add(known.id());
            }
            ids = List.copyOf(subjects);
        }
        if (facts.shareProfiles(ids).size() != ids.size()) unavailable();
        Facts caller =
                requireReady
                        ? facts.ownWithReadiness(issuer, actor.subject())
                        : facts.own(issuer, actor.subject());
        usable(caller);
        if (requireReady)
            org.las.log.authorization.PeopleAdmission.requireCaller(
                    Boolean.TRUE.equals(caller.ready()));
        if (login.expiresAt().isBefore(deadline)) deadline = login.expiresAt();
        T result = operation.apply(new Context(actor, caller, time.proof(), deadline));
        Facts current = facts.own(issuer, actor.subject());
        usable(current);
        if (!caller.sameAuthorization(current)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        time.before(deadline);
        return result;
    }

    /**
     * Used inside a locked transaction when the stored relationship or receipt identifies a
     * non-self operation.
     */
    public void requireReady(Context c) {
        if (c.caller().ready() != null) {
            org.las.log.authorization.PeopleAdmission.requireCaller(
                    Boolean.TRUE.equals(c.caller().ready()));
            return;
        }
        Facts caller = facts.ownWithReadiness(issuer, c.actor().subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
    }

    public SsoAccessObservation observe(UUID principal) {
        var target = facts.target(principal);
        if (target == null || !issuer.equals(target.issuer()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return access.current(target.subject());
    }

    public static void member(Context c) {
        if (!c.caller().member()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    public static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static void usable(Facts row) {
        if (row == null || !row.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (row.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (row.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
