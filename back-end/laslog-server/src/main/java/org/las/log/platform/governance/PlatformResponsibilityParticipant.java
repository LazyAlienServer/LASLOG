package org.las.log.platform.governance;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Each installed responsibility owner joins the platform transaction; implementations must not perform network I/O. */
public interface PlatformResponsibilityParticipant {
    record Impact(String domain,UUID resourceId,String effect,String version) { }
    String domain();
    List<Impact> preview(UUID principal,PlatformAdministratorService.AccessAction action);
    Set<UUID> apply(UUID principal,PlatformAdministratorService.AccessAction action,List<Impact> expected);
}
