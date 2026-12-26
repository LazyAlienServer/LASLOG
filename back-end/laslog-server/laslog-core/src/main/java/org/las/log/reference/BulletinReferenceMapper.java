package org.las.log.reference;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.api.ResourceReader;

@Mapper
public interface BulletinReferenceMapper {
    record Target(
            UUID id, UUID projectId, String title, String state, long version, Instant until) {}

    List<Target> announcements(
            @Param("caller") ResourceReader caller,
            @Param("ids") Set<UUID> ids,
            @Param("at") Instant at,
            @Param("target") ReferenceKey target,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<Target> polls(
            @Param("caller") ResourceReader caller,
            @Param("ids") Set<UUID> ids,
            @Param("at") Instant at,
            @Param("target") ReferenceKey target,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<UUID> announcementReaders(
            @Param("id") UUID id,
            @Param("ids") Set<UUID> ids,
            @Param("issuer") String issuer,
            @Param("at") Instant at);

    List<UUID> pollReaders(
            @Param("id") UUID id,
            @Param("ids") Set<UUID> ids,
            @Param("issuer") String issuer,
            @Param("at") Instant at);

    List<UUID> pinAnnouncements(@Param("ids") List<UUID> ids);

    List<UUID> pinPolls(@Param("ids") List<UUID> ids);
}
