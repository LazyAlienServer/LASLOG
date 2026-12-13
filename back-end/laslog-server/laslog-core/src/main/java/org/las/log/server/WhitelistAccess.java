package org.las.log.server;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.retention.BusinessTextProjection;

/**
 * Login and profile protection only. Server scope and target eligibility stay with the operation.
 */
final class WhitelistAccess {
    enum Mode {
        READ,
        WRITE,
        READY_READ,
        READY_WRITE
    }

    record Context(EntryActor actor, Facts caller) {}

    private final EntryMapper entry;
    private final AuthorizationFactsMapper facts;
    private final BusinessTextProjection text;
    private final BrowserLoginAuthority login;

    WhitelistAccess(
            EntryMapper entry,
            AuthorizationFactsMapper facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            String issuer,
            BusinessTextProjection text) {
        this.entry = entry;
        this.facts = facts;
        this.text = text;
        login = new BrowserLoginAuthority(entry, sessions, access, issuer);
    }

    <T> T ordinary(EntryActor actor, Mode mode, Function<Facts, T> work) {
        return login.ordinary(
                actor,
                () -> {
                    var caller = lockedCaller(actor, mode);
                    return text.current(() -> work.apply(caller));
                });
    }

    <T> T qualified(
            EntryActor actor, Mode mode, SsoAccessObservation target, Function<Context, T> work) {
        return login.qualifiedWith(actor, target, (session, evidence) -> locked(actor, mode, work));
    }

    <T> T recent(EntryActor actor, PasswordEvidenceCustody passwords, Function<Context, T> work) {
        return login.qualifiedWith(
                actor,
                null,
                (session, evidence) -> {
                    try {
                        return passwords.withRecent(
                                actor.login(), () -> locked(actor, Mode.READY_WRITE, work));
                    } catch (SecurityStateException expired) {
                        throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                    }
                });
    }

    private <T> T locked(EntryActor actor, Mode mode, Function<Context, T> work) {
        var context = new Context(actor, lockedCaller(actor, mode));
        return text.current(() -> work.apply(context));
    }

    private Facts lockedCaller(EntryActor actor, Mode mode) {
        boolean write = mode == Mode.WRITE || mode == Mode.READY_WRITE;
        boolean ready = mode == Mode.READY_READ || mode == Mode.READY_WRITE;
        if (!(write ? entry.exclusiveGate() : entry.shareGate()))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var initial = facts.own(actor.issuer(), actor.subject());
        caller(initial);
        facts.shareProfiles(List.of(initial.id()));
        var current =
                ready
                        ? facts.ownWithReadiness(actor.issuer(), actor.subject())
                        : facts.own(actor.issuer(), actor.subject());
        caller(current);
        if (ready) PeopleAdmission.requireCaller(Boolean.TRUE.equals(current.ready()));
        return current;
    }

    private static void caller(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    static <T> T safe(Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException | SsoStateUnavailableException | SecurityStateException expected) {
            throw expected;
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
}
