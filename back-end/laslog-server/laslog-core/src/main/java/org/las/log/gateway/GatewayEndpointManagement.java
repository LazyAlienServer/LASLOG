package org.las.log.gateway;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.infrastructure.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.ServerScopes;
import org.las.log.server.ServerText;

public final class GatewayEndpointManagement {
    private final GatewayManagementService management;
    private final GatewayEndpointService inventory;
    private final GatewayEndpointMapper endpoints;
    private final GatewayMapper gateways;
    private final GameExecutionQuery executions;
    private final ServerScopes servers;

    public GatewayEndpointManagement(
            GatewayManagementService management,
            GameExecutionQuery executions,
            GatewayEndpointService inventory,
            GatewayEndpointMapper endpoints,
            GatewayMapper gateways,
            ServerScopes servers) {
        this.management = management;
        this.inventory = inventory;
        this.endpoints = endpoints;
        this.gateways = gateways;
        this.executions = executions;
        this.servers = servers;
    }

    public record ServerBinding(
            UUID gatewayId,
            String gatewayName,
            String endpointName,
            boolean present,
            String revision) {}

    public record ServerBindings(UUID serverId, List<ServerBinding> items, boolean hasMore) {}

    public ServerBindings serverBindings(EntryActor actor, UUID server) {
        return management.browser(
                actor,
                false,
                principal -> {
                    if (servers.shareScope(server) == null)
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var rows = endpoints.serverBindings(server);
                    return new ServerBindings(
                            server,
                            rows.stream()
                                    .limit(100)
                                    .map(
                                            row ->
                                                    new ServerBinding(
                                                            row.gatewayId(),
                                                            row.gatewayName(),
                                                            row.endpointName(),
                                                            row.present(),
                                                            Long.toString(row.revision())))
                                    .toList(),
                            rows.size() > 100);
                });
    }

    public GatewayEndpointService.Inventory list(EntryActor actor, UUID gateway) {
        return management.browser(
                actor,
                false,
                principal -> {
                    required(gateways.share(gateway));
                    return inventory.view(gateway);
                });
    }

    public org.las.log.gateway.execution.GameExecutionStatus.Outcome<GatewayEndpointService.View>
            bind(
                    EntryActor actor,
                    UUID gateway,
                    String name,
                    UUID server,
                    String expected,
                    boolean confirmed,
                    String reason,
                    String requestId) {
        if (!confirmed || !GatewayEndpointService.validName(name))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        String why = ServerText.text(reason, 512, true, false);
        return management.browser(
                actor,
                true,
                principal -> {
                    var owner = required(gateways.lock(gateway));
                    if (!owner.state().equals("ACTIVE"))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var row = endpoints.get(gateway, name);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    new ResourceVersion(row.revision()).requireIfMatch(expected);
                    if (server != null) {
                        var target = servers.shareScope(server);
                        if (target == null || !target.state().equals("ACTIVE") || !row.present())
                            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    }
                    if (!Objects.equals(row.server(), server)) {
                        Instant time =
                                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                        var changed =
                                new GatewayEndpointMapper.Endpoint(
                                        row.id(),
                                        gateway,
                                        name,
                                        row.address(),
                                        row.port(),
                                        row.present(),
                                        Math.incrementExact(row.revision()),
                                        server,
                                        time);
                        require(endpoints.update(changed));
                        var desired =
                                endpoints.list(gateway).stream()
                                        .map(GatewayEndpointMapper.Endpoint::server)
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .sorted(Comparator.comparing(UUID::toString))
                                        .toList();
                        var old = gateways.scopes(gateway);
                        for (UUID previous : old)
                            if (!desired.contains(previous))
                                require(gateways.removeScope(gateway, previous));
                        for (UUID next : desired)
                            if (!old.contains(next)) require(gateways.addScope(gateway, next));
                        if (!gateways.scopes(gateway).equals(desired))
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        require(gateways.advance(gateway, time));
                        require(endpoints.advance(gateway, time));
                        UUID event =
                                management.record(
                                        actor, gateway, "GATEWAY_ENDPOINT_BOUND", why, requestId);
                        require(
                                endpoints.recordBinding(
                                        event,
                                        row.id(),
                                        gateway,
                                        principal,
                                        row.server(),
                                        server,
                                        changed.revision(),
                                        time));
                        if (!changed.equals(endpoints.get(gateway, name)))
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        if (!gateways.scopes(gateway).equals(desired))
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        if (server != null) {
                            var finalTarget = servers.shareScope(server);
                            if (finalTarget == null || !finalTarget.state().equals("ACTIVE"))
                                throw new ApiException(
                                        ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        }
                    }
                    return new org.las.log.gateway.execution.GameExecutionStatus.Outcome<>(
                            GatewayEndpointService.view(endpoints.get(gateway, name)),
                            org.las.log.gateway.execution.GameExecutionStatus.from(
                                    executions.forGateway(gateway)));
                });
    }

    private static GatewayMapper.Row required(GatewayMapper.Row row) {
        if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
