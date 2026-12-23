package org.las.log.gateway;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerText;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Human governance and first-only secret delivery; no service identity inherits a human principal.
 */
public final class GatewayManagementService {
    public record Detail(
            UUID gatewayId,
            String name,
            String state,
            String revision,
            String credentialGeneration,
            List<UUID> serverIds) {}

    public record Issued(
            UUID gatewayId,
            String revision,
            String credentialGeneration,
            String credential,
            boolean repeated) {
        @Override
        public String toString() {
            return "IssuedGateway[gatewayId=" + gatewayId + ", credential=REDACTED]";
        }
    }

    private static final UUID CREATE_RESOURCE = new UUID(0, 0);
    private final GatewayMapper mapper;
    private final GameExecutionQuery executions;
    private final EntryMapper entry;
    private final ServerMapper servers;
    private final GatewayCredentials credentials;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTransaction;

    public GatewayManagementService(
            GatewayMapper mapper,
            GameExecutionQuery executions,
            EntryMapper entry,
            ServerMapper servers,
            GatewayCredentials credentials,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.executions = executions;
        this.entry = entry;
        this.servers = servers;
        this.credentials = credentials;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        auditTransaction = new TransactionTemplate(transactions);
        auditTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<Detail> list(EntryActor actor) {
        return browser(
                actor,
                false,
                principal -> {
                    var rows = mapper.list();
                    if (rows.size() > 100) unavailable();
                    if (rows.isEmpty()) return List.of();
                    var scopes = new HashMap<UUID, List<UUID>>();
                    var ids = rows.stream().map(GatewayMapper.Summary::id).toList();
                    for (var scope : mapper.listScopes(ids)) {
                        scopes.computeIfAbsent(scope.gatewayId(), ignored -> new ArrayList<>())
                                .add(scope.serverId());
                    }
                    return rows.stream()
                            .map(
                                    row ->
                                            new Detail(
                                                    row.id(),
                                                    row.name(),
                                                    row.state(),
                                                    Long.toString(row.revision()),
                                                    Long.toString(row.generation()),
                                                    List.copyOf(
                                                            scopes.getOrDefault(
                                                                    row.id(), List.of()))))
                            .toList();
                });
    }

    public Detail detail(EntryActor actor, UUID id) {
        return browser(actor, false, principal -> view(required(mapper.share(id))));
    }

    public Issued create(
            EntryActor actor,
            String name,
            List<UUID> scope,
            String reason,
            boolean confirmed,
            String key,
            String requestId) {
        return mutation(
                actor,
                null,
                requestId,
                () -> {
                    String label = ServerText.text(name, 64, true, false),
                            why = reason(reason, confirmed);
                    List<UUID> ids =
                            scope != null && scope.isEmpty() ? List.of() : canonical(scope);
                    key(key);
                    return browser(
                            actor,
                            true,
                            principal -> {
                                String fingerprint = fingerprint(label, ids, why, null);
                                var previous =
                                        receipt(
                                                principal,
                                                "CREATE",
                                                CREATE_RESOURCE,
                                                key,
                                                fingerprint);
                                if (previous != null) return replay(previous);
                                if (mapper.atLimit(100)) unavailable();
                                validateServers(ids);
                                Instant time = now();
                                UUID id = BusinessIds.at(time);
                                var secret = credentials.issue(id);
                                require(
                                        mapper.insert(
                                                new GatewayMapper.Row(
                                                        id,
                                                        label,
                                                        "ACTIVE",
                                                        0,
                                                        1,
                                                        secret.keyId(),
                                                        secret.digest(),
                                                        time,
                                                        time,
                                                        null)));
                                addScopes(id, ids);
                                requireScopes(id, ids);
                                record(actor, id, "GATEWAY_CREATED", why, requestId);
                                save(
                                        principal,
                                        "CREATE",
                                        CREATE_RESOURCE,
                                        key,
                                        fingerprint,
                                        mapper.get(id));
                                validateServers(ids);
                                return new Issued(id, "0", "1", secret.token(), false);
                            });
                });
    }

    public Issued rotate(
            EntryActor actor,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    String why = reason(reason, confirmed);
                    key(key);
                    String fingerprint = fingerprint("ROTATE", List.of(), why, expected);
                    return browser(
                            actor,
                            true,
                            principal -> {
                                var previous = receipt(principal, "ROTATE", id, key, fingerprint);
                                if (previous != null) return replay(previous);
                                var row = active(mapper.lock(id));
                                version(row, expected);
                                var secret = credentials.issue(id);
                                require(mapper.rotate(id, secret.keyId(), secret.digest(), now()));
                                record(actor, id, "GATEWAY_CREDENTIAL_ROTATED", why, requestId);
                                var current = mapper.get(id);
                                save(principal, "ROTATE", id, key, fingerprint, current);
                                return new Issued(
                                        id,
                                        Long.toString(current.revision()),
                                        Long.toString(current.generation()),
                                        secret.token(),
                                        false);
                            });
                });
    }

    public Issued revoke(
            EntryActor actor,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return revokeOutcome(actor, id, reason, confirmed, expected, key, requestId).data();
    }

    public GameExecutionStatus.Outcome<Issued> revokeOutcome(
            EntryActor actor,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    String why = reason(reason, confirmed);
                    key(key);
                    String fingerprint = fingerprint("REVOKE", List.of(), why, expected);
                    return browser(
                            actor,
                            true,
                            principal -> {
                                var previous = receipt(principal, "REVOKE", id, key, fingerprint);
                                if (previous != null) return outcome(replay(previous));
                                var row = active(mapper.lock(id));
                                version(row, expected);
                                require(mapper.revoke(id, now()));
                                mapper.clearScopes(id);
                                requireScopes(id, List.of());
                                record(actor, id, "GATEWAY_REVOKED", why, requestId);
                                var current = mapper.get(id);
                                save(principal, "REVOKE", id, key, fingerprint, current);
                                return outcome(
                                        new Issued(
                                                id,
                                                Long.toString(current.revision()),
                                                Long.toString(current.generation()),
                                                null,
                                                false));
                            });
                });
    }

    public Issued scopes(
            EntryActor actor,
            UUID id,
            List<UUID> scope,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return scopesOutcome(actor, id, scope, reason, confirmed, expected, key, requestId).data();
    }

    public GameExecutionStatus.Outcome<Issued> scopesOutcome(
            EntryActor actor,
            UUID id,
            List<UUID> scope,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    String why = reason(reason, confirmed);
                    List<UUID> ids = canonical(scope);
                    key(key);
                    String fingerprint = fingerprint("SCOPES", ids, why, expected);
                    return browser(
                            actor,
                            true,
                            principal -> {
                                if (mapper.hasEndpointInventory(id))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var previous = receipt(principal, "SCOPES", id, key, fingerprint);
                                if (previous != null) return outcome(replay(previous));
                                var row = active(mapper.lock(id));
                                version(row, expected);
                                validateServers(ids);
                                var existing = mapper.scopes(id);
                                if (!existing.equals(ids)) {
                                    var additions = new LinkedHashSet<>(ids);
                                    // Only removed scopes fire the database's per-server reduction
                                    // trigger.
                                    for (UUID server : existing)
                                        if (!additions.remove(server))
                                            require(mapper.removeScope(id, server));
                                    addScopes(id, additions);
                                    require(mapper.advance(id, now()));
                                    record(actor, id, "GATEWAY_SCOPES_CHANGED", why, requestId);
                                }
                                requireScopes(id, ids);
                                var current = mapper.get(id);
                                save(principal, "SCOPES", id, key, fingerprint, current);
                                validateServers(ids);
                                return outcome(
                                        new Issued(
                                                id,
                                                Long.toString(current.revision()),
                                                Long.toString(current.generation()),
                                                null,
                                                false));
                            });
                });
    }

    private GameExecutionStatus.Outcome<Issued> outcome(Issued result) {
        return new GameExecutionStatus.Outcome<>(
                result, GameExecutionStatus.from(executions.forGateway(result.gatewayId())));
    }

    public GameExecutionStatus executionStatus(EntryActor actor, UUID id) {
        return browser(
                actor,
                false,
                principal -> {
                    required(mapper.share(id));
                    return GameExecutionStatus.from(executions.forGateway(id));
                });
    }

    <T> T browser(EntryActor actor, boolean recent, Function<UUID, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    java.util.function.Supplier<T> command =
                                            () -> {
                                                if (!(recent
                                                        ? entry.exclusiveGate()
                                                        : entry.shareGate())) unavailable();
                                                UUID principal = administrator(actor);
                                                if (!recent && !entry.shareProfile(principal))
                                                    unavailable();
                                                org.las.log.authorization.PeopleAdmission
                                                        .requireCaller(
                                                                entry.profileWithReadiness(
                                                                                principal)
                                                                        .ready());
                                                T result = work.apply(principal);
                                                administrator(actor);
                                                return result;
                                            };
                                    if (!recent) return command.get();
                                    try {
                                        return passwords.withRecent(actor.login(), command);
                                    } catch (SecurityStateException required) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    private UUID administrator(EntryActor actor) {
        var principal = entry.findPrincipal(actor.issuer(), actor.subject());
        PlatformAuthority.require(
                "platform.gateway.manage",
                principal,
                principal == null ? null : entry.profile(principal.id()),
                principal != null && entry.activeAdministrator(principal.id()));
        return principal.id();
    }

    private GatewayMapper.Receipt receipt(
            UUID actor, String operation, UUID resource, String key, String fingerprint) {
        if (!mapper.lockKey("gateway:" + actor + ":" + operation + ":" + resource + ":" + key))
            unavailable();
        var receipt = mapper.receipt(actor, operation, resource, key);
        if (receipt != null
                && (!now().isBefore(receipt.expiresAt())
                        || !Objects.equals(receipt.fingerprint(), fingerprint)))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        return receipt;
    }

    private void save(
            UUID actor,
            String operation,
            UUID resource,
            String key,
            String fingerprint,
            GatewayMapper.Row row) {
        Instant time = now();
        require(
                mapper.receiptInsert(
                        BusinessIds.at(time),
                        actor,
                        operation,
                        resource,
                        key,
                        fingerprint,
                        row.id(),
                        row.revision(),
                        row.generation(),
                        time,
                        time.plusSeconds(86400)));
    }

    private static Issued replay(GatewayMapper.Receipt receipt) {
        return new Issued(
                receipt.gatewayId(),
                Long.toString(receipt.revision()),
                Long.toString(receipt.generation()),
                null,
                true);
    }

    private Detail view(GatewayMapper.Row row) {
        return new Detail(
                row.id(),
                row.name(),
                row.state(),
                Long.toString(row.revision()),
                Long.toString(row.generation()),
                List.copyOf(mapper.scopes(row.id())));
    }

    private void validateServers(List<UUID> ids) {
        // Canonical UUID order matches ORDER BY server_id, including the shared lock order.
        if (!ids.isEmpty() && !servers.shareActiveIds(ids).equals(ids))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private void addScopes(UUID id, Collection<UUID> servers) {
        if (!servers.isEmpty() && mapper.addScopes(id, servers) != servers.size()) unavailable();
    }

    private void requireScopes(UUID id, List<UUID> expected) {
        if (!mapper.scopes(id).equals(expected)) unavailable();
    }

    UUID record(EntryActor actor, UUID id, String action, String reason, String requestId) {
        Instant time = now();
        UUID event = BusinessIds.at(time);
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                action,
                                id,
                                "SUCCEEDED",
                                reason,
                                null,
                                null,
                                requestId,
                                time,
                                time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
        return event;
    }

    private <T> T mutation(
            EntryActor actor, UUID target, String requestId, java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (RuntimeException failure) {
            String outcome = failure instanceof ApiException ? "DENIED" : "UNAVAILABLE";
            String reason =
                    failure instanceof ApiException known
                            ? known.code().name()
                            : "AUTHORIZATION_STATE_UNAVAILABLE";
            auditTransaction.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                "GATEWAY_MANAGEMENT_ATTEMPT",
                                                target,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
            if (failure instanceof ApiException
                    || failure instanceof SsoStateUnavailableException
                    || failure instanceof SecurityStateException) throw failure;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private static List<UUID> canonical(List<UUID> scope) {
        if (scope == null
                || scope.isEmpty()
                || scope.size() > 100
                || scope.stream().anyMatch(Objects::isNull)
                || new HashSet<>(scope).size() != scope.size()) invalid();
        return scope.stream().sorted(Comparator.comparing(UUID::toString)).toList();
    }

    private static String fingerprint(String name, List<UUID> ids, String reason, String version) {
        String value =
                name.length()
                        + ":"
                        + name
                        + "|"
                        + ids
                        + "|"
                        + reason.length()
                        + ":"
                        + reason
                        + "|"
                        + version;
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String reason(String value, boolean confirmed) {
        if (!confirmed) invalid();
        return ServerText.text(value, 512, true, false);
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static GatewayMapper.Row required(GatewayMapper.Row row) {
        if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private static GatewayMapper.Row active(GatewayMapper.Row row) {
        required(row);
        if (!row.state().equals("ACTIVE")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return row;
    }

    private static void version(GatewayMapper.Row row, String expected) {
        new ResourceVersion(row.revision()).requireIfMatch(expected);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
