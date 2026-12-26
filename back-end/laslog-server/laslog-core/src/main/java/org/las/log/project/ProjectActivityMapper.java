package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProjectActivityMapper {
    record Post(
            UUID id,
            UUID projectId,
            UUID author,
            String body,
            Instant publishedAt,
            Instant editedAt,
            long revision,
            boolean pinned,
            String imageOrder) {}

    record Row(
            UUID id,
            int source,
            Instant occurredAt,
            UUID author,
            String authorName,
            String body,
            Instant editedAt,
            Long revision,
            String title,
            String summary,
            UUID coverId,
            String event,
            UUID progressId,
            UUID completionId,
            String imageOrder) {}

    boolean suppressed(@Param("project") UUID project);

    boolean hasMissingImageDocument();

    Post find(@Param("project") UUID project, @Param("post") UUID post);

    UUID projectOf(@Param("post") UUID post);

    UUID pinned(@Param("project") UUID project);

    Row postRow(@Param("project") UUID project, @Param("post") UUID post);

    List<Row> timeline(
            @Param("project") UUID project,
            @Param("filter") String filter,
            @Param("workVisible") boolean workVisible,
            @Param("progressVisible") boolean progressVisible,
            @Param("afterAt") Instant afterAt,
            @Param("afterId") UUID afterId,
            @Param("afterSource") int afterSource,
            @Param("pinned") UUID pinned,
            @Param("limit") int limit);

    List<UUID> shareWorks(@Param("ids") List<UUID> ids);

    int insert(Post post);

    int edit(
            @Param("project") UUID project,
            @Param("post") UUID post,
            @Param("body") String body,
            @Param("imageOrder") String imageOrder,
            @Param("at") Instant at);

    int remove(@Param("project") UUID project, @Param("post") UUID post);

    int setPin(
            @Param("project") UUID project,
            @Param("post") UUID post,
            @Param("pinned") boolean pinned);

    int event(
            @Param("project") UUID project,
            @Param("event") UUID event,
            @Param("kind") String kind,
            @Param("progress") UUID progress,
            @Param("completion") UUID completion,
            @Param("at") Instant at);

    List<UUID> recipients(@Param("project") UUID project, @Param("issuer") String issuer);

    List<UUID> postCreator(
            @Param("project") UUID project,
            @Param("post") UUID post,
            @Param("issuer") String issuer,
            @Param("at") Instant at);
}
