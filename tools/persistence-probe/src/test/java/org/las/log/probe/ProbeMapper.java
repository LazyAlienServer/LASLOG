package org.las.log.probe;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.las.log.probe.ProbeModels.*;

@Mapper
public interface ProbeMapper {
    /** Deliberate schema drift used only to contrast generated-schema compilation. */
    @Select("SELECT missing_column FROM probe.projects")
    List<String> brokenProjection();
    List<ProjectView> projects(@Param("q") ProjectQuery query);
    long projectCount(@Param("q") ProjectQuery query);
    List<ApplicationView> applications(@Param("actor") UUID actor);
    Invitation lockInvitation(@Param("id") UUID id);
    boolean redeemed(@Param("invitation") UUID invitation, @Param("principal") UUID principal);
    int insertRedemption(@Param("id") UUID id, @Param("invitation") UUID invitation, @Param("principal") UUID principal);
    int incrementRedemption(@Param("invitation") UUID invitation);
    UUID claimIdentity(@Param("id") UUID id, @Param("minecraftUuid") UUID minecraftUuid, @Param("owner") UUID owner);
    int rename(@Param("project") UUID project, @Param("version") long version, @Param("name") String name);
    int audit(@Param("id") UUID id, @Param("target") UUID target);
    int outbox(@Param("id") UUID id, @Param("target") UUID target);
    List<UUID> lockPending(@Param("limit") int limit);
    int markClaimed(@Param("job") UUID job);
}
