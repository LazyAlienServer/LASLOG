package org.las.log.project.infrastructure;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.project.ManagedPersonProjects;

@Mapper
public interface ManagedPersonProjectsMapper {
    List<ManagedPersonProjects.Participation> list(
            @Param("id") UUID id,
            @Param("after") AdminHistoryPage.Position after,
            @Param("limit") int limit);
}
