package org.las.log.platform.profile.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ForegroundVisitMapper {
    record Visit(UUID principalId, Instant visitedAt) {}

    @Select(
            """
            <script>SELECT principal_id,visited_at FROM laslog.profile_foreground_visits WHERE principal_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach></script>
            """)
    List<Visit> visits(@Param("ids") List<UUID> ids);

    @Insert(
            """
            INSERT INTO laslog.profile_foreground_visits AS visit(principal_id,visited_at)
            SELECT #{id},#{now} WHERE NOT laslog.profile_is_suppressed(#{id})
              AND NOT EXISTS (SELECT 1 FROM laslog.profile_foreground_visits
                WHERE principal_id=#{id} AND visited_at > #{floor})
            ON CONFLICT(principal_id) DO UPDATE SET visited_at=excluded.visited_at
            WHERE visit.visited_at <= #{floor}
            """)
    void record(@Param("id") UUID id, @Param("now") Instant now, @Param("floor") Instant floor);
}
