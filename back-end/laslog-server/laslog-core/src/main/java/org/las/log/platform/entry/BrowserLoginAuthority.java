package org.las.log.platform.entry;

import java.time.Instant;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper.SessionRow;
import org.las.log.platform.entry.infrastructure.EntryMapper;

/** Selects login authority for an explicitly classified browser operation, not a domain permit. */
public final class BrowserLoginAuthority {
    private final EntryMapper entry;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final String issuer;

    public BrowserLoginAuthority(
            EntryMapper entry,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            String issuer) {
        this.entry = entry;
        this.sessions = sessions;
        this.access = access;
        this.issuer = issuer;
    }

    public BrowserLoginAuthority(
            EntryMapper entry, SessionTokenCustody sessions, SsoAccessObservationService access) {
        this(entry, sessions, access, null);
    }

    public <T> T ordinary(EntryActor actor, BiFunction<SessionRow, Instant, T> work) {
        if (actor.login().independentEpoch() == null) return qualified(actor, work);
        requireIssuer(actor);
        return sessions.withCurrentLogin(
                actor.login(),
                login -> {
                    requireActor(actor, login);
                    return work.apply(
                            login,
                            login.idleExpiresAt().isBefore(login.absoluteExpiresAt())
                                    ? login.idleExpiresAt()
                                    : login.absoluteExpiresAt());
                });
    }

    @FunctionalInterface
    public interface Reviewable<T> {
        T run(SessionRow login, Instant deadline, boolean qualified);
    }

    /** Start ordinary; any branch needing inherited review exits before disclosure/effects. */
    public <T> T reviewable(EntryActor actor, Reviewable<T> work) {
        if (actor.login().independentEpoch() != null)
            try {
                return ordinary(actor, (login, deadline) -> work.run(login, deadline, false));
            } catch (QualificationRequired review) {
                // Re-acquire in a new transaction in the qualification-to-custody lock order.
            }
        return qualified(actor, (login, deadline) -> work.run(login, deadline, true));
    }

    public static void requireQualification(boolean qualified) {
        if (!qualified) throw QualificationRequired.INSTANCE;
    }

    private static final class QualificationRequired extends RuntimeException {
        private static final QualificationRequired INSTANCE = new QualificationRequired();

        private QualificationRequired() {
            super(null, null, false, false);
        }
    }

    public <T> T ordinary(EntryActor actor, Supplier<T> work) {
        return ordinary(actor, (login, deadline) -> work.get());
    }

    public <T> T qualified(EntryActor actor, Supplier<T> work) {
        return qualified(actor, (login, deadline) -> work.get());
    }

    public <T> T qualified(EntryActor actor, BiFunction<SessionRow, Instant, T> work) {
        requireIssuer(actor);
        var observed = access.current(actor.subject());
        if (!actor.issuer().equals(observed.issuer())
                || !actor.subject().equals(observed.subject()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    pin(actor, login, observed);
                                    return work.apply(login, observed.validUntil());
                                }));
    }

    /**
     * Pin the caller and optional subject in one SSO transaction before locking the login. The
     * subject's decision is interpreted by the domain; only the caller must be allowed here.
     */
    public <T> T qualifiedWith(
            EntryActor actor,
            SsoAccessObservation subject,
            BiFunction<SessionRow, List<SsoAccessObservation>, T> work) {
        var observed = access.current(actor.subject());
        requireIssuer(actor);
        if (!actor.issuer().equals(observed.issuer())) throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var evidence = subject == null ? List.of(observed) : List.of(subject, observed);
        return access.withCurrentAll(
                evidence,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    pin(actor, login, observed);
                                    return work.apply(login, evidence);
                                }));
    }

    private void pin(EntryActor actor, SessionRow login, SsoAccessObservation observed) {
        requireActor(actor, login);
        if (entry.pinLoginEpoch(
                        login.loginId(), login.processGeneration(), observed.state().stateEpoch())
                != 1) throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
    }

    private void requireIssuer(EntryActor actor) {
        if (issuer != null && !issuer.equals(actor.issuer()))
            throw new SsoStateUnavailableException();
    }

    private static void requireActor(EntryActor actor, SessionRow login) {
        if (!actor.issuer().equals(login.issuer()) || !actor.subject().equals(login.subject()))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
    }
}
