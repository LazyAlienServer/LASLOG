package org.las.log.gateway.binding;

import static org.las.log.gateway.binding.BindingProtocol.*;

import java.time.*;
import java.util.*;
import java.util.function.BiFunction;
import org.las.log.api.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;

/**
 * Browser identity comes solely from the current SSO-backed local login; all checks/audit/claim are
 * one transaction.
 */
public final class MinecraftBrowserConfirmation {
    private final MinecraftBindingService bindings;
    private final MinecraftBindingMapper mapper;
    private final EntrySubjects.Command entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;

    public MinecraftBrowserConfirmation(
            MinecraftBindingService bindings,
            MinecraftBindingMapper mapper,
            EntrySubjects.Command entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions) {
        this.bindings = bindings;
        this.mapper = mapper;
        this.entry = entry;
        this.access = access;
        this.sessions = sessions;
    }

    public Inspect inspect(EntryActor actor, String token) {
        return browser(
                actor,
                (principal, epoch) -> {
                    var initial = bindings.verified(token);
                    var connection = bindings.connection(initial.connection(), initial.gateway());
                    var challenge = bindings.verified(token);
                    bindings.branch(connection, false);
                    var link = bindings.identity(connection);
                    bindings.live(challenge, connection);
                    owner(link, principal);
                    if (!challenge.state().equals("PENDING"))
                        throw new ApiException(ApiErrorCode.CHALLENGE_USED);
                    return new Inspect(
                            challenge.id(),
                            challenge.purpose(),
                            challenge.mode(),
                            challenge.name(),
                            challenge.expiresAt(),
                            link == null ? "UNBOUND" : "CURRENT_OWNER",
                            bindings.routeEffect(connection));
                });
    }

    public Confirmed confirm(EntryActor actor, String token, boolean confirmed, String requestId) {
        if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return browser(
                actor,
                (principal, epoch) -> {
                    var initial = bindings.verified(token);
                    var connection = bindings.connection(initial.connection(), initial.gateway());
                    var challenge = bindings.verified(token);
                    bindings.branch(connection, false);
                    var link = bindings.identity(connection);
                    owner(link, principal);
                    bindings.live(challenge, connection);
                    if (challenge.state().equals("CONSUMED")) {
                        var original = mapper.confirmedBy(challenge.id());
                        if (original == null
                                || !principal.equals(original.principal())
                                || !actor.login().loginId().equals(original.login())
                                || !actor.login().processGeneration().equals(original.generation())
                                || link == null
                                || !link.id().equals(challenge.link())
                                || !connection.state().equals("IDENTITY_CONFIRMED"))
                            throw new ApiException(ApiErrorCode.CHALLENGE_USED);
                        return new Confirmed(
                                challenge.id(),
                                challenge.result(),
                                connection.state(),
                                link.id(),
                                true);
                    }
                    if (!challenge.state().equals("PENDING")
                            || !connection.state().equals("AWAITING_CONFIRMATION"))
                        throw new ApiException(ApiErrorCode.CHALLENGE_USED);
                    String result = link == null ? "CREATED" : "EXISTING_OWNER_CONFIRMED";
                    Instant time = bindings.now();
                    if (link == null) {
                        link =
                                new Link(
                                        BusinessIds.at(time),
                                        connection.mode(),
                                        connection.uuid(),
                                        principal,
                                        time,
                                        null,
                                        "ACTIVE");
                        require(mapper.insertLink(link));
                    }
                    Long route = bindings.branch(connection, true);
                    require(mapper.consume(challenge.id(), principal, link.id(), result, time));
                    require(
                            mapper.confirmation(
                                    challenge.id(),
                                    principal,
                                    actor.login().loginId(),
                                    actor.login().processGeneration(),
                                    time));
                    require(
                            mapper.confirmConnection(
                                    connection.id(), link.id(), principal, route, epoch, time));
                    UUID event = BusinessIds.at(time);
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            actor.issuer(),
                                            actor.subject(),
                                            result.equals("CREATED")
                                                    ? "MINECRAFT_IDENTITY_BOUND"
                                                    : "MINECRAFT_CONNECTION_CONFIRMED",
                                            link.id(),
                                            "SUCCEEDED",
                                            connection.mode(),
                                            null,
                                            null,
                                            requestId,
                                            time,
                                            time.plusSeconds(90L * 86400))));
                    require(
                            entry.publish(
                                    event, principal, "MINECRAFT_CONNECTION_CONFIRMED", time));
                    var current = bindings.connection(connection.id(), connection.gateway());
                    bindings.branch(current, false);
                    bindings.live(mapper.challenge(challenge.id()), current);
                    var latest = mapper.active(connection.mode(), connection.uuid());
                    if (latest == null
                            || !latest.id().equals(link.id())
                            || !latest.principal().equals(principal)) unavailable();
                    return new Confirmed(
                            challenge.id(), result, "IDENTITY_CONFIRMED", link.id(), false);
                });
    }

    private <T> T browser(EntryActor actor, BiFunction<UUID, String, T> action) {
        var observation = access.current(actor.subject());
        if (!observation.issuer().equals(actor.issuer())) throw new SsoStateUnavailableException();
        if (observation.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(
                observation,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                () -> new ApiException(ApiErrorCode.SESSION_EXPIRED),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observation.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!entry.exclusiveGate()) unavailable();
                                    var principal =
                                            entry.findPrincipal(actor.issuer(), actor.subject());
                                    var profile =
                                            principal == null
                                                    ? null
                                                    : entry.profile(principal.id());
                                    if (profile == null)
                                        throw new ApiException(ApiErrorCode.ONBOARDING_REQUIRED);
                                    if (principal.terminal())
                                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                                    if (profile.suspended())
                                        throw new ApiException(
                                                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
                                    return action.apply(
                                            principal.id(), observation.state().stateEpoch());
                                }));
    }

    private static void owner(Link link, UUID principal) {
        if (link != null && !link.principal().equals(principal))
            throw new ApiException(ApiErrorCode.IDENTITY_UNAVAILABLE);
    }

    private static void require(int rows) {
        if (rows != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
