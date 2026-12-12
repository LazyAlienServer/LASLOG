package org.las.log.platform.profile;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.las.log.platform.profile.infrastructure.ProfileMapper;

/** Current labels only, in the caller's authorized transaction. Missing entries stay anonymous. */
public final class CommunityDisplayNames {
    private final ProfileMapper profiles;
    private final String issuer;

    public CommunityDisplayNames(ProfileMapper profiles, String issuer) {
        this.profiles = profiles;
        this.issuer = issuer;
    }

    public Map<UUID, String> visible(List<UUID> principals) {
        if (principals.isEmpty()) return Map.of();
        return profiles.communityNames(issuer, principals).stream()
                .collect(Collectors.toMap(ProfileMapper.CommunityName::principal, ProfileMapper.CommunityName::name));
    }
}
