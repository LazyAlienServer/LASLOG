package org.las.log.platform.profile;

import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.infrastructure.ProfileMapper;

/** Reads the thumbnail while the resource owner holds its exact attribution or ballot proof. */
public final class ScopedAvatarQuery {
    @FunctionalInterface
    interface AuthorizedRead {
        byte[] read(
                EntryActor caller,
                UUID resource,
                UUID target,
                AvatarBudget.Lease lease,
                Function<UUID, byte[]> thumbnail);
    }

    private final AvatarBudget budget;
    private final ProfileMapper profiles;
    private final AuthorizedRead work;
    private final AuthorizedRead namedBallot;

    ScopedAvatarQuery(
            AvatarBudget budget,
            ProfileMapper profiles,
            AuthorizedRead work,
            AuthorizedRead namedBallot) {
        this.budget = budget;
        this.profiles = profiles;
        this.work = work;
        this.namedBallot = namedBallot;
    }

    public byte[] work(EntryActor caller, UUID id, UUID target, AvatarBudget.Lease lease) {
        return work.read(
                caller,
                id,
                target,
                lease,
                principal -> {
                    budget.requireOpen();
                    return png(profiles.workAttributionAvatar(id, principal, caller.issuer()));
                });
    }

    public byte[] namedBallot(EntryActor caller, UUID id, UUID target, AvatarBudget.Lease lease) {
        return namedBallot.read(
                caller,
                id,
                target,
                lease,
                principal -> {
                    budget.requireOpen();
                    return png(profiles.namedPollAvatar(id, principal, caller.issuer()));
                });
    }

    private static byte[] png(ProfileMapper.ResourceAvatar avatar) {
        if (avatar == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return avatar.thumbPng();
    }
}
