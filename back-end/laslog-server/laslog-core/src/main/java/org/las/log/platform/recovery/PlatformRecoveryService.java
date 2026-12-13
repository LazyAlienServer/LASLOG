package org.las.log.platform.recovery;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.InvitationSecrets;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper.Claim;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper.Operation;

/**
 * No host issuance/confirmation HTTP endpoint. Browser activation requires both prior host evidence
 * and current identity gates.
 */
public final class PlatformRecoveryService {
    public record State(
            UUID claimId,
            String mode,
            String state,
            Instant expiresAt,
            Instant recoveryExpiresAt) {}

    public record AdministratorView(
            UUID id,
            String issuer,
            UUID subject,
            boolean active,
            boolean member,
            boolean suspended,
            boolean usable) {}

    private record AdminEvidence(
            List<RecoveryMapper.Administrator> rows, List<SsoAccessObservation> observations) {}

    private final RecoveryMapper mapper;
    private final EntryMapper entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final InvitationSecrets secrets;
    private final Clock clock;
    private final String issuer;

    public PlatformRecoveryService(
            RecoveryMapper mapper,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SecurityStateProperties keys,
            Clock clock,
            String issuer) {
        this.mapper = mapper;
        this.entry = entry;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.secrets = new InvitationSecrets(keys, "LASLOG host claim v1");
        this.clock = clock;
        this.issuer = issuer;
    }

    public State bind(EntryActor actor, String token) {
        UUID id = secrets.reference(token);
        return browser(
                actor,
                () -> {
                    mapper.lockGate();
                    var claim = mapper.lockClaim(id);
                    claimTime(claim);
                    if (!claim.issuer().equals(actor.issuer())
                            || !secrets.matches(token, claim.keyId(), claim.digest())) invalid();
                    if (!"ISSUED".equals(claim.state())) {
                        own(claim, actor);
                        return view(claim);
                    }
                    require(
                            mapper.bind(
                                    id,
                                    actor.subject(),
                                    actor.login().loginId(),
                                    actor.login().processGeneration(),
                                    now()));
                    audit(
                            id,
                            null,
                            "BROWSER_BOUND",
                            null,
                            actor.subject(),
                            null,
                            null,
                            "PASSWORD_VERIFIED");
                    return view(mapper.claim(id));
                });
    }

    public State state(EntryActor actor, UUID id) {
        return browser(
                actor,
                () -> {
                    var claim = mapper.claim(id);
                    own(claim, actor);
                    return view(claim);
                });
    }

    public State activate(EntryActor actor, UUID id) {
        var admins = adminEvidence();
        return browser(
                actor,
                admins,
                () -> {
                    var gate = mapper.lockGate();
                    checkAdminSnapshot(admins);
                    var claim = mapper.lockClaim(id);
                    own(claim, actor);
                    if ("CLOSED".equals(claim.state())
                            && "BOOTSTRAP".equals(claim.mode())
                            && claim.activatedAt() != null) return view(claim);
                    if ("ACTIVATED".equals(claim.state())) {
                        recoveryTime(claim);
                        return view(claim);
                    }
                    claimTime(claim);
                    if (!"HOST_CONFIRMED".equals(claim.state()) || claim.receipt() == null)
                        invalid();
                    checkMode(gate, claim.mode(), admins);
                    audit(
                            id,
                            null,
                            "AUTHORITY_ACTIVATING",
                            claim.operator(),
                            actor.subject(),
                            null,
                            claim.receipt(),
                            claim.mode());
                    Instant time = now();
                    require(
                            mapper.activate(
                                    id,
                                    time,
                                    "RECOVERY".equals(claim.mode())
                                            ? time.plusSeconds(3600)
                                            : null));
                    if ("BOOTSTRAP".equals(claim.mode())) {
                        establish(actor, claim, id, claim.operator(), claim.receipt());
                        require(mapper.advanceGate(true));
                        require(mapper.close(id));
                    } else {
                        notifyAdministrators(actor, id, "RECOVERY_ACTIVATED", null);
                        require(mapper.advanceGate(true));
                    }
                    claimTime(claim);
                    return view(mapper.claim(id));
                });
    }

    public List<AdministratorView> administrators(EntryActor actor, UUID claimId) {
        var snapshot = adminEvidence();
        return browser(
                actor,
                snapshot,
                () -> {
                    mapper.lockGate();
                    var claim = mapper.lockClaim(claimId);
                    own(claim, actor);
                    recoveryTime(claim);
                    checkAdminSnapshot(snapshot);
                    return snapshot.rows().stream()
                            .map(
                                    admin ->
                                            new AdministratorView(
                                                    admin.id(),
                                                    admin.issuer(),
                                                    admin.subject(),
                                                    admin.active(),
                                                    admin.member(),
                                                    admin.suspended(),
                                                    usable(admin, snapshot)))
                            .toList();
                });
    }

    public Operation prepare(
            EntryActor actor, UUID claimId, String action, UUID target, String reason) {
        if (action == null
                || !List.of("ESTABLISH_SELF", "SUSPEND_ADMIN", "CLOSE_RECOVERY").contains(action)
                || reason == null
                || reason.isBlank()
                || reason.length() > 512
                || reason.chars().anyMatch(Character::isISOControl)) invalid();
        var snapshot = adminEvidence();
        return browser(
                actor,
                snapshot,
                () -> {
                    mapper.lockGate();
                    var claim = mapper.lockClaim(claimId);
                    own(claim, actor);
                    recoveryTime(claim);
                    checkAdminSnapshot(snapshot);
                    if (mapper.pendingOperation(claimId) != null) invalid();
                    if ("ESTABLISH_SELF".equals(action)) {
                        if (target != null) invalid();
                        noUsable(snapshot);
                    } else if ("SUSPEND_ADMIN".equals(action)) {
                        var admin =
                                snapshot.rows().stream()
                                        .filter(row -> row.id().equals(target))
                                        .findFirst()
                                        .orElseThrow(
                                                () ->
                                                        new ApiException(
                                                                ApiErrorCode.STATE_CONFLICT));
                        if (usable(admin, snapshot) || !admin.active()) invalid();
                    } else if (target != null) invalid();
                    var operation =
                            new Operation(
                                    BusinessIds.at(now()),
                                    claimId,
                                    action,
                                    target,
                                    "PREPARED",
                                    reason,
                                    now(),
                                    null,
                                    null,
                                    null,
                                    null);
                    require(mapper.insertOperation(operation));
                    audit(
                            claimId,
                            operation.id(),
                            "OPERATION_PREPARED",
                            null,
                            actor.subject(),
                            target,
                            null,
                            reason);
                    return operation;
                });
    }

    public Operation pending(EntryActor actor, UUID claimId) {
        return browser(
                actor,
                () -> {
                    mapper.lockGate();
                    var claim = mapper.lockClaim(claimId);
                    own(claim, actor);
                    recoveryTime(claim);
                    return mapper.pendingOperation(claimId);
                });
    }

    public State apply(EntryActor actor, UUID operationId) {
        var snapshot = adminEvidence();
        return browser(
                actor,
                snapshot,
                () -> {
                    mapper.lockGate();
                    var operation = mapper.lockOperation(operationId);
                    if (operation == null) invalid();
                    var claim = mapper.lockClaim(operation.claimId());
                    own(claim, actor);
                    if ("APPLIED".equals(operation.state())) return view(claim);
                    recoveryTime(claim);
                    checkAdminSnapshot(snapshot);
                    if (!"HOST_CONFIRMED".equals(operation.state()) || operation.receipt() == null)
                        invalid();
                    audit(
                            claim.id(),
                            operation.id(),
                            "OPERATION_APPLYING",
                            operation.operator(),
                            actor.subject(),
                            operation.target(),
                            operation.receipt(),
                            operation.reason());
                    switch (operation.action()) {
                        case "ESTABLISH_SELF" -> {
                            noUsable(snapshot);
                            establish(
                                    actor,
                                    claim,
                                    operation.id(),
                                    operation.operator(),
                                    operation.receipt());
                            require(mapper.close(claim.id()));
                        }
                        case "SUSPEND_ADMIN" -> {
                            var target =
                                    snapshot.rows().stream()
                                            .filter(row -> row.id().equals(operation.target()))
                                            .findFirst()
                                            .orElseThrow(
                                                    () ->
                                                            new ApiException(
                                                                    ApiErrorCode.STATE_CONFLICT));
                            if (usable(target, snapshot)) invalid();
                            require(mapper.suspendAdministrator(target.id()));
                        }
                        case "CLOSE_RECOVERY" -> require(mapper.close(claim.id()));
                        default -> invalid();
                    }
                    // The selected operation must not be cancelled before its APPLIED transition.
                    require(mapper.applyOperation(operation.id(), now()));
                    notifyAdministrators(
                            actor, operation.id(), "RECOVERY_OPERATION", operation.target());
                    if (!"SUSPEND_ADMIN".equals(operation.action()))
                        mapper.cancelOperations(claim.id());
                    require(mapper.advanceGate(true));
                    recoveryTime(claim);
                    return view(mapper.claim(claim.id()));
                });
    }

    public List<RecoveryMapper.Audit> audit(EntryActor actor, UUID claimId) {
        return browser(
                actor,
                () -> {
                    var claim = mapper.claim(claimId);
                    own(claim, actor);
                    recoveryTime(claim);
                    return mapper.auditFor(claimId);
                });
    }

    private <T> T browser(EntryActor actor, Supplier<T> work) {
        return browser(actor, new AdminEvidence(List.of(), List.of()), work);
    }

    private <T> T browser(EntryActor actor, AdminEvidence admins, Supplier<T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !actor.issuer().equals(observed.issuer())) invalid();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var observations = new java.util.ArrayList<>(admins.observations());
        observations.add(observed);
        return access.withCurrentAll(
                observations,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject())) invalid();
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (observed.state().decision()
                                            != SsoAccessState.Decision.ALLOWED)
                                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                                    return passwords.withRecent(
                                            actor.login(),
                                            () -> {
                                                mapper.lockGate();
                                                var principal =
                                                        entry.findPrincipal(
                                                                actor.issuer(), actor.subject());
                                                if (principal != null) {
                                                    if (principal.terminal()) invalid();
                                                    var profile = entry.profile(principal.id());
                                                    if (profile != null && profile.suspended())
                                                        throw new ApiException(
                                                                ApiErrorCode
                                                                        .PLATFORM_ACCESS_SUSPENDED);
                                                }
                                                return work.get();
                                            });
                                }));
    }

    private AdminEvidence adminEvidence() {
        var rows = mapper.administrators();
        if (rows.size() > 100) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var observations =
                rows.stream()
                        .filter(
                                row ->
                                        row.active()
                                                && row.member()
                                                && !row.suspended()
                                                && !row.terminal())
                        .map(
                                row -> {
                                    if (!issuer.equals(row.issuer()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                    return access.current(row.subject());
                                })
                        .toList();
        return new AdminEvidence(rows, observations);
    }

    private void checkAdminSnapshot(AdminEvidence snapshot) {
        if (!mapper.administrators().equals(snapshot.rows()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private boolean usable(RecoveryMapper.Administrator admin, AdminEvidence snapshot) {
        return admin.active()
                && admin.member()
                && !admin.suspended()
                && !admin.terminal()
                && snapshot.observations().stream()
                        .anyMatch(
                                row ->
                                        row.subject().equals(admin.subject())
                                                && row.state().decision()
                                                        == SsoAccessState.Decision.ALLOWED);
    }

    private void noUsable(AdminEvidence snapshot) {
        if (snapshot.rows().stream().anyMatch(row -> usable(row, snapshot)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private void checkMode(RecoveryMapper.Gate gate, String mode, AdminEvidence snapshot) {
        if ("BOOTSTRAP".equals(mode)) {
            if (gate.initialized() || !snapshot.rows().isEmpty()) invalid();
        } else {
            if (!gate.initialized()) invalid();
            noUsable(snapshot);
        }
    }

    private void establish(
            EntryActor actor, Claim claim, UUID operationId, String operator, String receipt) {
        entry.ensurePrincipal(
                new EntryMapper.Principal(
                        BusinessIds.at(now()), actor.issuer(), actor.subject(), false));
        var principal = entry.lockPrincipal(actor.issuer(), actor.subject());
        if (principal.terminal()) invalid();
        var profile = entry.profile(principal.id());
        if (profile != null && profile.suspended())
            throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (profile == null) require(entry.insertProfile(principal.id(), now(), true));
        else if (!profile.member()) require(entry.promote(principal.id()));
        require(mapper.insertAdministrator(principal.id(), now()));
        UUID event = BusinessIds.at(now());
        require(
                entry.audit(
                        new EntryMapper.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                "HOST_ADMIN_ESTABLISHED",
                                principal.id(),
                                "SUCCEEDED",
                                "DUAL_AUDIT_CONFIRMED",
                                null,
                                "MEMBER",
                                operationId.toString(),
                                now(),
                                now().atOffset(java.time.ZoneOffset.UTC)
                                        .plusYears(2)
                                        .toInstant())));
        for (var admin : mapper.administrators())
            require(entry.notify(event, admin.id(), "HOST_ADMIN_ESTABLISHED", now()));
        audit(
                claim.id(),
                operationId,
                "ADMIN_ESTABLISHED",
                operator,
                actor.subject(),
                principal.id(),
                receipt,
                "DUAL_AUDIT_CONFIRMED");
    }

    private void notifyAdministrators(EntryActor actor, UUID operation, String kind, UUID target) {
        notifyAdministrators(actor.issuer(), actor.subject(), operation, kind, target);
    }

    private void notifyAdministrators(
            String actorIssuer, UUID subject, UUID operation, String kind, UUID target) {
        UUID event = BusinessIds.at(now());
        require(
                entry.audit(
                        new EntryMapper.Audit(
                                event,
                                actorIssuer,
                                subject,
                                kind,
                                target,
                                "SUCCEEDED",
                                "DUAL_AUDIT_CONFIRMED",
                                null,
                                null,
                                operation.toString(),
                                now(),
                                now().atOffset(java.time.ZoneOffset.UTC)
                                        .plusYears(2)
                                        .toInstant())));
        for (var admin : mapper.administrators())
            require(entry.notify(event, admin.id(), kind, now()));
    }

    private void own(Claim claim, EntryActor actor) {
        if (claim == null
                || !actor.issuer().equals(claim.issuer())
                || !actor.subject().equals(claim.subject())
                || !actor.login().loginId().equals(claim.loginId())
                || !actor.login().processGeneration().equals(claim.generation())) invalid();
    }

    private void claimTime(Claim claim) {
        if (claim == null
                || !now().isBefore(claim.expiresAt())
                || now().isBefore(claim.createdAt())) invalid();
    }

    private void recoveryTime(Claim claim) {
        if (claim == null
                || !"RECOVERY".equals(claim.mode())
                || !"ACTIVATED".equals(claim.state())
                || claim.recoveryExpiresAt() == null
                || !now().isBefore(claim.recoveryExpiresAt())) invalid();
    }

    private State view(Claim claim) {
        String state = claim.state();
        if (!List.of("CLOSED", "ACTIVATED").contains(state) && !now().isBefore(claim.expiresAt()))
            state = "EXPIRED";
        if ("ACTIVATED".equals(state)
                && claim.recoveryExpiresAt() != null
                && !now().isBefore(claim.recoveryExpiresAt())) state = "EXPIRED";
        return new State(
                claim.id(), claim.mode(), state, claim.expiresAt(), claim.recoveryExpiresAt());
    }

    private void audit(
            UUID claim,
            UUID operation,
            String phase,
            String operator,
            UUID subject,
            UUID target,
            String receipt,
            String reason) {
        require(
                mapper.audit(
                        new RecoveryMapper.Audit(
                                BusinessIds.at(now()),
                                claim,
                                operation,
                                phase,
                                operator,
                                issuer,
                                subject,
                                target,
                                now(),
                                receipt,
                                reason,
                                now().atOffset(java.time.ZoneOffset.UTC)
                                        .plusYears(2)
                                        .toInstant())));
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
