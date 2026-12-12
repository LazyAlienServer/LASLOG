package org.las.log.project;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.governance.PlatformAccessAction;
import org.las.log.platform.governance.PlatformResponsibilityParticipant;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Actual project responsibility owner, including ownership loss caused by platform demotion. */
public final class ProjectResponsibilityParticipant implements PlatformResponsibilityParticipant {
    private final ProjectAccountLifecycleMapper mapper;
    public ProjectResponsibilityParticipant(ProjectAccountLifecycleMapper mapper){this.mapper=mapper;}
    @Override public String domain(){return "projects";}
    @Override public List<Impact> preview(UUID principal,PlatformAccessAction action){
        return action==PlatformAccessAction.DEMOTE?mapper.preview(principal):List.of();
    }
    @Override public Set<UUID> apply(UUID principal,PlatformAccessAction action,List<Impact> expected){
        if(!TransactionSynchronizationManager.isActualTransactionActive())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if(!preview(principal,action).equals(expected))throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return action==PlatformAccessAction.DEMOTE?Set.copyOf(mapper.endDemoted(principal)):Set.of();
    }
}
