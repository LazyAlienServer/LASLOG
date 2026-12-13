package org.las.log.gateway;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.infrastructure.*;
import org.las.log.gateway.infrastructure.GatewayEndpointMapper.Endpoint;

/**
 * Gateway inventory is discovery only. Only a current human administrator may bind business
 * identity.
 */
public final class GatewayEndpointService {
    public record Discovered(String serverName, String address, int port) {}

    public record View(
            UUID endpointId,
            String serverName,
            String address,
            int port,
            boolean present,
            String revision,
            UUID serverId) {}

    public record Inventory(String revision, List<View> endpoints) {}

    private final GatewayEndpointMapper endpoints;
    private final GatewayServiceIdentity identities;
    private final Clock clock;

    public GatewayEndpointService(
            GatewayEndpointMapper endpoints, GatewayServiceIdentity identities, Clock clock) {
        this.endpoints = endpoints;
        this.identities = identities;
        this.clock = clock;
    }

    public Inventory read(GatewayServiceIdentity.Proof proof) {
        return identities.withCurrent(proof, null, () -> view(proof.gatewayId()));
    }

    public Inventory synchronize(
            GatewayServiceIdentity.Proof proof, String expected, List<Discovered> items) {
        if (expected == null
                || !expected.matches("0|[1-9][0-9]{0,18}")
                || items == null
                || items.size() > 100) invalid();
        long revision;
        try {
            revision = Long.parseLong(expected);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        var names = new HashSet<String>();
        for (var item : items) {
            if (item == null
                    || !validName(item.serverName())
                    || !names.add(item.serverName())
                    || item.address() == null
                    || !item.address().matches("[A-Za-z0-9._:%-]{1,255}")
                    || item.port() < 1
                    || item.port() > 65535) invalid();
        }
        return identities.withExclusive(
                proof,
                () -> {
                    var old = endpoints.list(proof.gatewayId());
                    if (old.size() > 100) unavailable();
                    long current =
                            Optional.ofNullable(endpoints.inventory(proof.gatewayId())).orElse(0L);
                    if (current != revision)
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    if (new HashSet<>(old.stream().map(Endpoint::name).toList()).size()
                                    + items.stream()
                                            .filter(
                                                    item ->
                                                            old.stream()
                                                                    .noneMatch(
                                                                            row ->
                                                                                    row.name()
                                                                                            .equals(
                                                                                                    item
                                                                                                            .serverName())))
                                            .count()
                            > 100) unavailable();
                    Instant time =
                            clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                    endpoints.ensure(proof.gatewayId(), time);
                    boolean changed = false;
                    for (var item : items) {
                        var row =
                                old.stream()
                                        .filter(value -> value.name().equals(item.serverName()))
                                        .findFirst()
                                        .orElse(null);
                        if (row == null) {
                            require(
                                    endpoints.insert(
                                            new Endpoint(
                                                    BusinessIds.at(time),
                                                    proof.gatewayId(),
                                                    item.serverName(),
                                                    item.address(),
                                                    item.port(),
                                                    true,
                                                    0,
                                                    null,
                                                    time)));
                            changed = true;
                        } else if (!row.present()
                                || !row.address().equals(item.address())
                                || row.port() != item.port()) {
                            require(
                                    endpoints.update(
                                            new Endpoint(
                                                    row.id(),
                                                    row.gateway(),
                                                    row.name(),
                                                    item.address(),
                                                    item.port(),
                                                    true,
                                                    Math.incrementExact(row.revision()),
                                                    row.server(),
                                                    time)));
                            changed = true;
                        }
                    }
                    for (var row : old)
                        if (row.present() && !names.contains(row.name())) {
                            require(
                                    endpoints.update(
                                            new Endpoint(
                                                    row.id(),
                                                    row.gateway(),
                                                    row.name(),
                                                    row.address(),
                                                    row.port(),
                                                    false,
                                                    Math.incrementExact(row.revision()),
                                                    row.server(),
                                                    time)));
                            changed = true;
                        }
                    if (changed) require(endpoints.advance(proof.gatewayId(), time));
                    var result = view(proof.gatewayId());
                    if (!result.endpoints().stream()
                            .filter(View::present)
                            .map(row -> new Discovered(row.serverName(), row.address(), row.port()))
                            .sorted(Comparator.comparing(Discovered::serverName))
                            .toList()
                            .equals(
                                    items.stream()
                                            .sorted(Comparator.comparing(Discovered::serverName))
                                            .toList())) unavailable();
                    for (var previous : old) {
                        var currentRow = endpoints.get(proof.gatewayId(), previous.name());
                        if (currentRow == null
                                || !Objects.equals(currentRow.server(), previous.server()))
                            unavailable();
                    }
                    return result;
                });
    }

    public Inventory view(UUID gateway) {
        var rows = endpoints.list(gateway);
        if (rows.size() > 100) unavailable();
        return new Inventory(
                Long.toString(Optional.ofNullable(endpoints.inventory(gateway)).orElse(0L)),
                rows.stream().map(GatewayEndpointService::view).toList());
    }

    public static View view(Endpoint row) {
        return new View(
                row.id(),
                row.name(),
                row.address(),
                row.port(),
                row.present(),
                Long.toString(row.revision()),
                row.server());
    }

    public static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,64}");
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
