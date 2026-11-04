package org.las.log.platform.visitor;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

public enum VisitorCapability {
    SERVER_CONTENT_READ("server.content.read",ScopeType.SERVER),
    PROJECT_CONTENT_READ("project.content.read",ScopeType.PROJECT),
    WORK_READ("work.read",ScopeType.WORK),
    ANNOUNCEMENT_READ("announcement.read",ScopeType.ANNOUNCEMENT),
    POLL_READ("poll.read",ScopeType.POLL),
    POLL_VOTE("poll.vote",ScopeType.POLL),
    SERVER_ACCESS_QUALIFY("server.access.qualify",ScopeType.SERVER);
    public enum ScopeType { SERVER,PROJECT,WORK,ANNOUNCEMENT,POLL }
    private final String key;private final ScopeType scopeType;
    VisitorCapability(String key,ScopeType scopeType){var definition=org.las.log.authorization.CapabilityCatalog.require(key);
        if(!definition.visitorGrantable() || !definition.scopeType().name().equals(scopeType.name()))throw new IllegalStateException("Visitor catalog mismatch");this.key=key;this.scopeType=scopeType;}
    public String key(){return key;}public ScopeType scopeType(){return scopeType;}
    public static VisitorCapability from(String key){return java.util.Arrays.stream(values()).filter(v->v.key.equals(key)).findFirst().orElseThrow(()->new ApiException(ApiErrorCode.INVALID_REQUEST));}
}
