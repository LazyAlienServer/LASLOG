package org.las.log.platform.profile;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.authorization.CapabilityCatalog;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceResolver;

/** The people directory owns name disclosure. Contacts are never queried here. */
public final class ProfileReferenceOwner implements ReferenceResolver.Owner {
    private static final CapabilityCatalog.Definition DIRECTORY =
            CapabilityCatalog.require("people.directory.read");
    private final ProfileMapper profiles;

    public ProfileReferenceOwner(ProfileMapper profiles) {
        this.profiles = profiles;
    }

    @Override
    public ReferenceKey.Kind kind() {
        return ReferenceKey.Kind.USER;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty()
                || !Boolean.TRUE.equals(reader.ready())
                || !PlatformAuthority.candidate(
                        DIRECTORY,
                        reader.entered(),
                        reader.terminal(),
                        reader.suspended(),
                        reader.member(),
                        reader.administrator())) return List.of();
        var initial = profiles.referenceNames(reader.issuer(), ids);
        if (!initial.equals(profiles.referenceNames(reader.issuer(), ids)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return initial.stream()
                .map(
                        row ->
                                new ReferenceProjection(
                                        kind(),
                                        row.principal(),
                                        null,
                                        row.name(),
                                        null,
                                        null,
                                        null))
                .toList();
    }
}
