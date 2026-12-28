package org.las.log.platform.profile;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.las.log.platform.profile.infrastructure.ProfileMapper;

/** Current labels only, in the caller's authorized transaction. Missing entries stay anonymous. */
public final class CommunityDisplayNames {
    public record Label(String name, boolean member, boolean hasAvatar) {}

    private final ProfileMapper profiles;
    private final String issuer;

    public CommunityDisplayNames(ProfileMapper profiles, String issuer) {
        this.profiles = profiles;
        this.issuer = issuer;
    }

    public Map<UUID, String> visible(List<UUID> principals) {
        if (principals.isEmpty()) return Map.of();
        return profiles.communityNames(issuer, principals, false).stream()
                .collect(
                        Collectors.toMap(
                                ProfileMapper.CommunityName::principal,
                                ProfileMapper.CommunityName::name));
    }

    public Map<UUID, Label> labels(List<UUID> principals) {
        if (principals.isEmpty()) return Map.of();
        return profiles.communityNames(issuer, principals, true).stream()
                .collect(
                        Collectors.toMap(
                                ProfileMapper.CommunityName::principal,
                                row -> new Label(row.name(), row.member(), row.hasAvatar())));
    }
}
