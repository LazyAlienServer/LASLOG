package org.las.log.probe;

import java.util.List;
import java.util.UUID;
import org.las.log.probe.ProbeModels.*;

/** Same contract/fixtures for both libraries, not a production repository API. */
public interface Candidate {
    String name();
    List<ProjectView> projects(ProjectQuery query);
    long projectCount(ProjectQuery query);
    List<ApplicationView> applications(UUID actor);
    Invitation lockInvitation(UUID id);
    boolean redeemed(UUID invitation, UUID principal);
    void consumePlace(UUID invitation, UUID principal);
    boolean claimIdentity(UUID minecraftUuid, UUID owner);
    int rename(UUID project, long expectedVersion, String name);
    void audit(UUID target);
    void outbox(UUID target);
    List<UUID> lockPending(int limit);
    void markClaimed(UUID job);
}
