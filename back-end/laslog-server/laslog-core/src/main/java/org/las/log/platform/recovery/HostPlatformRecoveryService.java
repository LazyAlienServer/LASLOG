package org.las.log.platform.recovery;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.InvitationSecrets;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper.Claim;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Host-side recovery maintenance. This service deliberately has no browser session dependencies.
 */
public final class HostPlatformRecoveryService {
    public record Issued(UUID claimId, String mode, Instant expiresAt, String token) {
        @Override
        public String toString() {
            return "IssuedHostClaim[REDACTED]";
        }
    }

    public record HostView(
            UUID claimId,
            String mode,
            String state,
            String issuer,
            UUID subject,
            Instant expiresAt) {}

    private record AdminEvidence(
            List<RecoveryMapper.Administrator> rows, List<SsoAccessObservation> observations) {}

    private final RecoveryMapper mapper;
    private final PlatformJournal journal;
    private final SsoAccessObservationService access;
    private final InvitationSecrets secrets;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate transaction;

    public HostPlatformRecoveryService(
            RecoveryMapper mapper,
            PlatformJournal journal,
            SsoAccessObservationService access,
            SecurityStateProperties keys,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.journal = journal;
        this.access = access;
        this.secrets = new InvitationSecrets(keys, "LASLOG host claim v1");
        this.clock = clock;
        this.issuer = issuer;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Issued issue(String mode, String operator) {
        validateOperator(operator);
        if (mode == null || !List.of("BOOTSTRAP", "RECOVERY").contains(mode)) invalid();
        var admins = adminEvidence();
        return access.withCurrentAll(
                admins.observations(),
                () -> {
                    var gate = mapper.lockGate();
                    checkAdminSnapshot(admins);
                    checkMode(gate, mode, admins);
                    mapper.closeExpired(now());
                    if (mapper.openClaim() != null) invalid();
                    Instant created = now();
                    UUID id = BusinessIds.at(created);
                    var secret = secrets.issue(id);
                    require(
                            mapper.insertClaim(
                                    new Claim(
                                            id,
                                            mode,
                                            "ISSUED",
                                            issuer,
                                            created,
                                            created.plusSeconds(600),
                                            operator,
                                            secret.keyId(),
                                            secret.digest(),
                                            null,
                                            null,
                                            null,
                                            null,
                                            null,
                                            null,
                                            null,
                                            null)));
                    audit(id, null, "HOST_ISSUED", operator, null, null, null, mode);
                    return new Issued(id, mode, created.plusSeconds(600), secret.token());
                });
    }

    public HostView inspectHost(UUID id) {
        var claim = mapper.claim(id);
        if (claim == null) invalid();
        return new HostView(
                claim.id(),
                claim.mode(),
                claim.state(),
                claim.issuer(),
                claim.subject(),
                claim.expiresAt());
    }

    public void confirmHost(
            UUID id,
            String expectedIssuer,
            UUID expectedSubject,
            String operator,
            HostSecurityAudit os) {
        validateOperator(operator);
        Claim prepared =
                transaction.execute(
                        status -> {
                            mapper.lockGate();
                            var claim = mapper.lockClaim(id);
                            claimTime(claim);
                            if (!List.of("BOUND", "HOST_CONFIRMED").contains(claim.state())
                                    || !claim.issuer().equals(expectedIssuer)
                                    || !java.util.Objects.equals(claim.subject(), expectedSubject))
                                invalid();
                            audit(
                                    id,
                                    null,
                                    "HOST_CONFIRM_PREPARED",
                                    operator,
                                    claim.subject(),
                                    null,
                                    null,
                                    "IDENTITY_CONFIRMED");
                            return claim;
                        });
        if ("HOST_CONFIRMED".equals(prepared.state())) return;
        String receipt =
                os.append(
                        new HostSecurityAudit.Evidence(
                                id,
                                id,
                                "CLAIM_CONFIRM",
                                operator,
                                prepared.issuer(),
                                prepared.subject(),
                                null,
                                "IDENTITY_CONFIRMED"));
        receipt(receipt);
        transaction.execute(
                status -> {
                    mapper.lockGate();
                    var current = mapper.lockClaim(id);
                    claimTime(current);
                    if (!sameBinding(prepared, current)) invalid();
                    if ("HOST_CONFIRMED".equals(current.state())) return null;
                    if (!"BOUND".equals(current.state())) invalid();
                    require(mapper.confirm(id, operator, receipt, now()));
                    audit(
                            id,
                            null,
                            "HOST_CONFIRMED",
                            operator,
                            current.subject(),
                            null,
                            receipt,
                            "OS_RECEIVED");
                    claimTime(current);
                    return null;
                });
    }

    public RecoveryOperation hostOperation(UUID id) {
        var operation = mapper.operation(id);
        if (operation == null) invalid();
        return operation;
    }

    public void confirmOperation(UUID id, String operator, HostSecurityAudit os) {
        validateOperator(operator);
        var prepared =
                transaction.execute(
                        status -> {
                            mapper.lockGate();
                            var operation = mapper.lockOperation(id);
                            if (operation == null
                                    || !List.of("PREPARED", "HOST_CONFIRMED")
                                            .contains(operation.state())) invalid();
                            var claim = mapper.lockClaim(operation.claimId());
                            recoveryTime(claim);
                            audit(
                                    claim.id(),
                                    id,
                                    "OPERATION_HOST_PREPARED",
                                    operator,
                                    claim.subject(),
                                    operation.target(),
                                    null,
                                    operation.reason());
                            return operation;
                        });
        if ("HOST_CONFIRMED".equals(prepared.state())) return;
        var claim = mapper.claim(prepared.claimId());
        String receipt =
                os.append(
                        new HostSecurityAudit.Evidence(
                                id,
                                claim.id(),
                                prepared.action(),
                                operator,
                                claim.issuer(),
                                claim.subject(),
                                prepared.target(),
                                prepared.reason()));
        receipt(receipt);
        transaction.execute(
                status -> {
                    mapper.lockGate();
                    var current = mapper.lockOperation(id);
                    var active = mapper.lockClaim(current.claimId());
                    recoveryTime(active);
                    if ("HOST_CONFIRMED".equals(current.state())) return null;
                    if (!current.equals(prepared)) invalid();
                    require(mapper.confirmOperation(id, operator, receipt, now()));
                    audit(
                            active.id(),
                            id,
                            "OPERATION_HOST_CONFIRMED",
                            operator,
                            active.subject(),
                            current.target(),
                            receipt,
                            current.reason());
                    recoveryTime(active);
                    return null;
                });
    }

    public void closeHost(UUID id, String operator, HostSecurityAudit os) {
        validateOperator(operator);
        var prepared =
                transaction.execute(
                        status -> {
                            mapper.lockGate();
                            var claim = mapper.lockClaim(id);
                            if (claim == null) invalid();
                            audit(
                                    id,
                                    null,
                                    "HOST_CLOSE_PREPARED",
                                    operator,
                                    claim.subject(),
                                    null,
                                    null,
                                    "HOST_CANCELLED");
                            return claim;
                        });
        if ("CLOSED".equals(prepared.state())) return;
        String receipt =
                os.append(
                        new HostSecurityAudit.Evidence(
                                id,
                                id,
                                "HOST_CLOSE",
                                operator,
                                prepared.issuer(),
                                prepared.subject(),
                                null,
                                "HOST_CANCELLED"));
        receipt(receipt);
        transaction.execute(
                status -> {
                    mapper.lockGate();
                    var current = mapper.lockClaim(id);
                    if ("CLOSED".equals(current.state())) return null;
                    if (!current.equals(prepared)) invalid();
                    require(mapper.close(id));
                    mapper.cancelOperations(id);
                    audit(
                            id,
                            null,
                            "HOST_CLOSED",
                            operator,
                            prepared.subject(),
                            null,
                            receipt,
                            "HOST_CANCELLED");
                    if ("ACTIVATED".equals(prepared.state())
                            && "RECOVERY".equals(prepared.mode())) {
                        notifyAdministrators(
                                prepared.issuer(),
                                prepared.subject(),
                                id,
                                "RECOVERY_HOST_CLOSED",
                                null);
                    }
                    return null;
                });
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

    private void notifyAdministrators(
            String actorIssuer, UUID subject, UUID operation, String kind, UUID target) {
        UUID event = BusinessIds.at(now());
        require(
                journal.audit(
                        new PlatformJournal.Audit(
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
            require(journal.publish(event, admin.id(), kind, now()));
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
                        new RecoveryAudit(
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

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static boolean sameBinding(Claim a, Claim b) {
        return java.util.Objects.equals(a.subject(), b.subject())
                && java.util.Objects.equals(a.loginId(), b.loginId())
                && java.util.Objects.equals(a.generation(), b.generation());
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void receipt(String value) {
        if (value == null || value.isBlank() || value.length() > 256)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void validateOperator(String value) {
        if (value == null
                || value.isBlank()
                || value.length() > 256
                || value.chars().anyMatch(Character::isISOControl)) invalid();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
