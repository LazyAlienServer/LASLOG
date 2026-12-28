package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.reference.ReferenceKey;

@Mapper
public interface ProjectCompletionMapper {
    record Row(Instant completedAt, Instant reopenedAt, String summaryMarkdown) {}

    record PageRow(UUID completionId, Instant completedAt, Instant reopenedAt, long total) {}

    record UnboundSource(UUID completionId, UUID projectId, String summaryMarkdown) {}

    record Source(UUID completionId, UUID projectId, String title, Instant authorityUntil) {}

    int insert(
            @Param("project") UUID project,
            @Param("completion") UUID completion,
            @Param("audit") UUID audit,
            @Param("summary") String summary,
            @Param("at") Instant at);

    int reopen(@Param("project") UUID project, @Param("at") Instant at);

    Row find(@Param("project") UUID project, @Param("completion") UUID completion);

    List<PageRow> history(
            @Param("project") UUID project,
            @Param("limit") int limit,
            @Param("offset") long offset);

    List<UnboundSource> unboundSources(@Param("after") UUID after, @Param("limit") int limit);

    List<Source> readableSources(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("at") Instant at,
            @Param("target") ReferenceKey target,
            @Param("after") UUID after,
            @Param("limit") int limit);

    UUID firstUpload(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("key") UUID key);

    int bindFirstUpload(
            @Param("project") UUID project,
            @Param("completion") UUID completion,
            @Param("principal") UUID principal,
            @Param("key") UUID key);

    void clearFirstUpload(@Param("project") UUID project, @Param("completion") UUID completion);
}
