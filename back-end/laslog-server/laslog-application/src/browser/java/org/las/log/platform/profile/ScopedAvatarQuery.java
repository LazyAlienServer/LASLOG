package org.las.log.platform.profile;

import java.util.UUID;
import org.las.log.api.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.las.log.poll.PollService;
import org.las.log.work.WorkAttributionService;

/** A scoped avatar can only be read inside the owning resource's authorization callback. */
public final class ScopedAvatarQuery {
    private final AvatarBudget budget;
    private final ProfileMapper profiles;
    private final WorkAttributionService works;
    private final PollService polls;

    ScopedAvatarQuery(
            AvatarBudget budget,
            ProfileMapper profiles,
            WorkAttributionService works,
            PollService polls) {
        this.budget = budget;
        this.profiles = profiles;
        this.works = works;
        this.polls = polls;
    }

    public byte[] work(EntryActor caller, UUID work, UUID target, AvatarBudget.Lease lease) {
        return works.avatar(
                caller,
                work,
                target,
                lease,
                principal -> {
                    budget.requireOpen();
                    return png(profiles.workAttributionAvatar(work, principal, caller.issuer()));
                });
    }

    public byte[] namedBallot(EntryActor caller, UUID poll, UUID target, AvatarBudget.Lease lease) {
        return polls.avatar(
                caller,
                poll,
                target,
                caller.issuer(),
                lease,
                principal -> {
                    budget.requireOpen();
                    return png(profiles.namedPollAvatar(poll, principal, caller.issuer()));
                });
    }

    private static byte[] png(ProfileMapper.ResourceAvatar avatar) {
        if (avatar == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return avatar.thumbPng();
    }
}
