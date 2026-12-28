package org.las.log.platform.governance;

import java.util.List;
import java.util.UUID;

/** Announcement recipients for assignment changes, never a list of current permissions. */
public interface AssignmentChanges extends AuthorityRevision {
    List<UUID> administratorRecipientIds();
}
