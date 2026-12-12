package org.las.log.time;

import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TimeProofMapper {
    @Update("UPDATE laslog.gateway_time_generation SET generation=#{generation} WHERE singleton")
    int activate(@Param("generation") UUID generation);
    @Select("SELECT generation FROM laslog.gateway_time_generation WHERE singleton FOR SHARE")
    UUID current();
    @Select("SELECT EXISTS(SELECT 1 FROM laslog.gateway_login_attempts WHERE attempt_id=#{id} AND time_generation=#{generation})")
    boolean attempt(@Param("id") UUID id,@Param("generation") UUID generation);
    @Select("SELECT EXISTS(SELECT 1 FROM laslog.minecraft_binding_challenges WHERE challenge_id=#{id} AND time_generation=#{generation})")
    boolean challenge(@Param("id") UUID id,@Param("generation") UUID generation);
    @Select("SELECT EXISTS(SELECT 1 FROM laslog.gateway_admission_decisions WHERE decision_id=#{id} AND time_generation=#{generation})")
    boolean admission(@Param("id") UUID id,@Param("generation") UUID generation);
}
