package org.las.log.project;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.project.ProjectTaskGraph.Edge;
import org.las.log.project.ProjectTaskGraph.Group;
import org.las.log.project.ProjectTaskGraph.Node;
import org.las.log.project.ProjectTaskGraph.Scope;

@Mapper
public interface ProjectTaskGraphMapper {
    List<Group> groups(UUID project);

    List<Node> nodes(
            @Param("project") UUID project, @Param("scope") Scope scope, @Param("limit") int limit);

    List<Node> neighbors(
            @Param("project") UUID project,
            @Param("ids") List<UUID> ids,
            @Param("limit") int limit);

    List<Edge> edges(
            @Param("project") UUID project,
            @Param("ids") List<UUID> ids,
            @Param("limit") int limit);
}
