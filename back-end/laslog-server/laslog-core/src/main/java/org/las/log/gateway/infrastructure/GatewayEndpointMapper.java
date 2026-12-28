package org.las.log.gateway.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface GatewayEndpointMapper {
    record Endpoint(
            UUID id,
            UUID gateway,
            String name,
            String address,
            int port,
            boolean present,
            long revision,
            UUID server,
            Instant updatedAt) {}

    record Admission(UUID gateway, UUID transfer, UUID endpoint, long revision, String name) {}

    record ServerBinding(
            UUID gatewayId,
            String gatewayName,
            String endpointName,
            boolean present,
            long revision) {}

    List<ServerBinding> serverBindings(@Param("server") UUID server);

    List<Endpoint> list(@Param("gateway") UUID gateway);

    Endpoint get(@Param("gateway") UUID gateway, @Param("name") String name);

    Endpoint lock(@Param("gateway") UUID gateway, @Param("name") String name);

    Long inventory(@Param("gateway") UUID gateway);

    int ensure(@Param("gateway") UUID gateway, @Param("time") Instant time);

    int advance(@Param("gateway") UUID gateway, @Param("time") Instant time);

    int insert(Endpoint row);

    int update(Endpoint row);

    Admission admission(@Param("gateway") UUID gateway, @Param("transfer") UUID transfer);

    int insertAdmission(Admission row);

    int recordBinding(
            @Param("event") UUID event,
            @Param("endpoint") UUID endpoint,
            @Param("gateway") UUID gateway,
            @Param("actor") UUID actor,
            @Param("previous") UUID previous,
            @Param("next") UUID next,
            @Param("revision") long revision,
            @Param("time") Instant time);
}
