package org.las.log.platform.visitor;

import java.util.List;
import java.util.UUID;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;

/** Actual domain storage controls scopes/admission/lifecycle and reduction effects in the caller's DB transaction. */
public interface VisitorResourceOwner {
    record Scope(ScopeType type,UUID id,String revision,boolean assignable) { }
    record Resource(UUID id,Scope scope,String revision,boolean usable,boolean visitorAdmitted) { }
    ScopeType type();
    default boolean supports(VisitorCapability capability){return capability.scopeType()==type();}
    Scope assignmentScope(UUID scopeId,VisitorCapability capability);
    Resource resolve(UUID resourceId,VisitorCapability capability);
    void assignmentsChanged(UUID principal,VisitorCapability capability,Scope scope,List<VisitorAssignmentService.Assignment> effective);
}
