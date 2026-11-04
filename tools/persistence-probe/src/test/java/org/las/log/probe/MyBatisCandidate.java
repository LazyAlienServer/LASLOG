package org.las.log.probe;

import java.util.List;
import java.util.UUID;
import org.las.log.probe.ProbeModels.*;

public final class MyBatisCandidate implements Candidate {
    private final ProbeMapper mapper;
    public MyBatisCandidate(ProbeMapper mapper) { this.mapper = mapper; }
    @Override public String name() { return "mybatis"; }
    @Override public List<ProjectView> projects(ProjectQuery query) { return mapper.projects(query); }
    @Override public long projectCount(ProjectQuery query) { return mapper.projectCount(query); }
    @Override public List<ApplicationView> applications(UUID actor) { return mapper.applications(actor); }
    @Override public Invitation lockInvitation(UUID id) { return mapper.lockInvitation(id); }
    @Override public boolean redeemed(UUID invitation, UUID principal) { return mapper.redeemed(invitation, principal); }
    @Override public void consumePlace(UUID invitation, UUID principal) {
        mapper.insertRedemption(UUID.randomUUID(), invitation, principal);
        mapper.incrementRedemption(invitation);
    }
    @Override public boolean claimIdentity(UUID minecraftUuid, UUID owner) {
        return mapper.claimIdentity(UUID.randomUUID(), minecraftUuid, owner) != null;
    }
    @Override public int rename(UUID project, long version, String name) { return mapper.rename(project, version, name); }
    @Override public void audit(UUID target) { mapper.audit(UUID.randomUUID(), target); }
    @Override public void outbox(UUID target) { mapper.outbox(UUID.randomUUID(), target); }
    @Override public List<UUID> lockPending(int limit) { return mapper.lockPending(limit); }
    @Override public void markClaimed(UUID job) { mapper.markClaimed(job); }
}
