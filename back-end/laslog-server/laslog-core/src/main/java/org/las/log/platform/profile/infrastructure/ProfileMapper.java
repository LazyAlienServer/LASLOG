package org.las.log.platform.profile.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.api.text.SearchTerms;
import org.las.log.platform.entry.infrastructure.EntryMapper;

@Mapper
public interface ProfileMapper {
    record Row(
            UUID id,
            boolean member,
            String displayName,
            String bio,
            Instant enteredAt,
            Instant updatedAt,
            long revision,
            Instant handleChangedAt) {
        @Override
        public String toString() {
            return "ProfileRow[REDACTED]";
        }
    }

    record OwnDetails(String handle, String qq, boolean hasAvatar) {
        @Override
        public String toString() {
            return "OwnProfileDetails[REDACTED]";
        }
    }

    record Target(UUID id, String issuer, UUID subject, boolean member) {}

    record CommunityName(UUID principal, String name, boolean member, boolean hasAvatar) {}

    record ReferenceName(UUID principal, String name) {}

    List<ReferenceName> referenceNames(
            @Param("issuer") String issuer, @Param("ids") java.util.Set<UUID> ids);

    record DirectoryRow(
            UUID id,
            String handle,
            String displayName,
            boolean member,
            boolean administrator,
            boolean hasAvatar) {}

    record NumberedDirectoryRow(
            UUID id,
            String handle,
            String displayName,
            boolean member,
            boolean administrator,
            boolean hasAvatar,
            long total) {}

    record GovernanceRow(
            UUID id,
            String handle,
            String displayName,
            boolean member,
            boolean administrator,
            boolean hasAvatar,
            boolean suspended,
            boolean ready) {}

    record Detail(
            UUID id,
            String handle,
            String displayName,
            String bio,
            boolean member,
            boolean administrator,
            boolean hasAvatar,
            String qq) {
        @Override
        public String toString() {
            return "ProfileDetail[REDACTED]";
        }
    }

    record DirectoryFilter(
            String issuer,
            String pattern,
            boolean handleOnly,
            String kind,
            String state,
            UUID exactId,
            UUID after,
            int limit) {}

    EntryMapper.Profile shareCallerProfile(@Param("id") UUID id);

    UUID shareCommunityTarget(@Param("issuer") String issuer, @Param("id") UUID id);

    boolean callerReady(@Param("id") UUID id);

    List<DirectoryRow> community(@Param("filter") DirectoryFilter filter);

    List<NumberedDirectoryRow> numberedCommunity(
            @Param("issuer") String issuer,
            @Param("pattern") String pattern,
            @Param("handleOnly") boolean handleOnly,
            @Param("kind") String kind,
            @Param("byName") boolean byName,
            @Param("limit") int limit,
            @Param("offset") long offset);

    record SearchRow(
            UUID principalId,
            String handle,
            String displayName,
            String defaultGameName,
            boolean hasAvatar,
            int rank) {}

    List<SearchRow> searchMembers(
            @Param("issuer") String issuer,
            @Param("search") SearchTerms search,
            @Param("limit") int limit,
            @Param("offset") long offset);

    long countMemberSearch(@Param("issuer") String issuer, @Param("search") SearchTerms search);

    List<CommunityName> communityNames(
            @Param("issuer") String issuer,
            @Param("ids") List<UUID> ids,
            @Param("withAvatar") boolean withAvatar);

    Detail communityDetail(
            @Param("issuer") String issuer, @Param("id") UUID id, @Param("handle") String handle);

    List<GovernanceRow> governance(@Param("filter") DirectoryFilter filter);

    record Population(long members, long visitors) {}

    Population governancePopulation(@Param("issuer") String issuer);

    String memberContact(@Param("issuer") String issuer, @Param("id") UUID id);

    record Avatar(byte[] png) {}

    record AvatarSource(byte[] png, byte[] thumbPng, long revision) {}

    record ResourceAvatar(UUID principalId, byte[] thumbPng) {}

    Row own(@Param("issuer") String issuer, @Param("subject") UUID subject);

    Row lockOwn(@Param("issuer") String issuer, @Param("subject") UUID subject);

    OwnDetails ownDetails(@Param("id") UUID id);

    int update(
            @Param("id") UUID id,
            @Param("revision") long revision,
            @Param("displayName") String displayName,
            @Param("bio") String bio,
            @Param("time") Instant time);

    boolean suppressed(@Param("id") UUID id);

    boolean hasAvatar(@Param("id") UUID id);

    Avatar avatar(@Param("id") UUID id, @Param("thumbnail") boolean thumbnail);

    int putAvatarPair(@Param("id") UUID id, @Param("png") byte[] png, @Param("thumb") byte[] thumb);

    AvatarSource avatarSource(@Param("id") UUID id, @Param("missingOnly") boolean missingOnly);

    int backfillAvatarThumbnail(
            @Param("id") UUID id, @Param("revision") long revision, @Param("thumb") byte[] thumb);

    java.util.List<UUID> avatarIds(
            @Param("after") UUID after,
            @Param("limit") int limit,
            @Param("missingOnly") boolean missingOnly);

    UUID lockAvatarProfile(@Param("id") UUID id);

    ResourceAvatar workAttributionAvatar(
            @Param("work") UUID work,
            @Param("principal") UUID principal,
            @Param("issuer") String issuer);

    ResourceAvatar namedPollAvatar(
            @Param("poll") UUID poll,
            @Param("principal") UUID principal,
            @Param("issuer") String issuer);

    Avatar communityAvatar(
            @Param("target") UUID target,
            @Param("issuer") String issuer,
            @Param("thumbnail") boolean thumbnail);

    int deleteAvatar(@Param("id") UUID id);

    String contact(@Param("id") UUID id);

    int putContact(@Param("id") UUID id, @Param("qq") String qq);

    int deleteContact(@Param("id") UUID id);

    int touch(@Param("id") UUID id, @Param("revision") long revision, @Param("time") Instant time);

    int claimHandle(
            @Param("id") UUID id, @Param("issuer") String issuer, @Param("handle") String handle);

    int deactivateCurrentHandle(@Param("id") UUID id);

    int updateInitialization(
            @Param("id") UUID id,
            @Param("revision") long revision,
            @Param("displayName") String displayName,
            @Param("setDisplayName") boolean setDisplayName,
            @Param("handleChangedAt") Instant handleChangedAt,
            @Param("time") Instant time);

    int updateHandleChange(
            @Param("id") UUID id, @Param("revision") long revision, @Param("time") Instant time);
}
