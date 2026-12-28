package org.las.log.gateway.binding.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.gateway.binding.MinecraftDisplay;
import org.las.log.identity.session.OwnMinecraftIdentities;

@Mapper
public interface MinecraftDisplayMapper {
    List<OwnMinecraftIdentities.Binding> bindings(
            @Param("principal") UUID principal,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    List<OwnMinecraftIdentities.DisplayBinding> workspaceBindings(
            @Param("principal") UUID principal);

    int choose(@Param("principal") UUID principal, @Param("linkRef") UUID linkRef);

    List<MinecraftDisplay.Summary> summaries(@Param("ids") List<UUID> ids);

    List<MinecraftDisplay.Account> accounts(@Param("id") UUID id);
}
