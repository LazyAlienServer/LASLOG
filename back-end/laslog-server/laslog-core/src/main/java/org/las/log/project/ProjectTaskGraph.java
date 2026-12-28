package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.missing;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectTaskQueries.State;

/** Bounded relationship read for qualified current project members. No graph data is stored. */
public final class ProjectTaskGraph {
    private static final int MAX_NODES = 200;
    private static final int MAX_EDGES = 800;

    public enum Limit {
        NODES,
        EDGES
    }

    public record Scope(UUID stageId, boolean ungrouped, UUID taskId, boolean neighbors) {}

    public record Group(UUID stageId, String title) {}

    public record Node(UUID taskId, UUID stageId, String title, State state) {}

    public record Edge(UUID taskId, UUID prerequisiteId) {}

    public record Projection(List<Node> nodes, List<Edge> edges) {}

    public record View(
            UUID projectId,
            String projectName,
            String projectType,
            boolean archived,
            List<Group> groups,
            Limit limitExceeded,
            Projection graph) {}

    private final ProjectTaskAccess access;
    private final ProjectTaskGraphMapper mapper;

    ProjectTaskGraph(ProjectTaskAccess access, ProjectTaskGraphMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public View read(EntryActor actor, UUID projectId, Scope scope) {
        return access.run(
                actor,
                false,
                caller -> {
                    var proof = access.read(caller, projectId, true);
                    var project = proof.access().project();
                    var groups = mapper.groups(projectId);
                    if (scope.stageId() != null
                            && groups.stream().noneMatch(g -> g.stageId().equals(scope.stageId())))
                        missing();
                    var seeds = mapper.nodes(projectId, scope, MAX_NODES + 1);
                    if (seeds.isEmpty() && scope.taskId() != null) missing();
                    var result = project(projectId, scope, seeds);
                    access.finishRead(caller, proof);
                    return new View(
                            projectId,
                            project.name(),
                            project.projectType(),
                            "ARCHIVED".equals(project.lifecycle()),
                            groups,
                            result.limit(),
                            result.projection());
                });
    }

    private record Result(Limit limit, Projection projection) {}

    private Result project(UUID project, Scope scope, List<Node> seeds) {
        if (seeds.size() > MAX_NODES) return new Result(Limit.NODES, null);
        if (seeds.isEmpty()) return new Result(null, new Projection(List.of(), List.of()));
        var ids = new ArrayList<UUID>(seeds.size());
        for (var node : seeds) ids.add(node.taskId());
        List<Node> nodes = seeds;
        if (scope.neighbors()) {
            var adjacent = mapper.neighbors(project, ids, MAX_NODES - seeds.size() + 1);
            if (seeds.size() + adjacent.size() > MAX_NODES) return new Result(Limit.NODES, null);
            if (!adjacent.isEmpty()) {
                nodes = new ArrayList<>(seeds.size() + adjacent.size());
                nodes.addAll(seeds);
                nodes.addAll(adjacent);
                for (var node : adjacent) ids.add(node.taskId());
            }
        }
        var edges = ids.size() == 1 ? List.<Edge>of() : mapper.edges(project, ids, MAX_EDGES + 1);
        return edges.size() > MAX_EDGES
                ? new Result(Limit.EDGES, null)
                : new Result(null, new Projection(nodes, edges));
    }
}
