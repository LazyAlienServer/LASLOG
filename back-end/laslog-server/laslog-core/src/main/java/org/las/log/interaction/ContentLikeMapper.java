package org.las.log.interaction;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ContentLikeMapper {
    record Count(UUID id, long count, boolean liked) {}

    record NoticeCounts(long currentCount, long windowCount) {}

    List<Count> counts(
            @Param("kind") ContentLikes.Kind kind,
            @Param("ids") List<UUID> ids,
            @Param("viewer") UUID viewer);

    List<ContentLikes.Person> people(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("beforeTime") Instant beforeTime,
            @Param("beforeId") UUID beforeId,
            @Param("limit") int limit);

    int like(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("liker") UUID liker,
            @Param("at") Instant at);

    int unlike(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("liker") UUID liker);

    int window(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("recipient") UUID recipient,
            @Param("start") Instant start,
            @Param("event") UUID event);

    ContentLikes.Window windowFor(@Param("event") UUID event, @Param("recipient") UUID recipient);

    NoticeCounts noticeCounts(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("recipient") UUID recipient,
            @Param("start") Instant start,
            @Param("end") Instant end);

    List<ContentLikes.RecentLiker> recentLikers(
            @Param("kind") ContentLikes.Kind kind,
            @Param("id") UUID id,
            @Param("recipient") UUID recipient);
}
