package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.time.TimeAuthority;

/**
 * Parent-level facts only. Content owners still check their resource and any visitor assignment.
 */
public final class ProjectContentAccess {
    public enum Audience {
        MEMBER,
        CHECK_VISITOR,
        HIDDEN
    }

    public record AnnouncementManagement(boolean direct, Instant until) {}

    private final ProjectMapper projects;
    private final ProjectMembershipMapper memberships;
    private final TimeAuthority time;

    public ProjectContentAccess(
            ProjectMapper projects, ProjectMembershipMapper memberships, TimeAuthority time) {
        this.projects = projects;
        this.memberships = memberships;
        this.time = time;
    }

    private ProjectMapper.Access access(Facts caller, UUID id) {
        return projects.access(
                id,
                caller.id(),
                caller.member(),
                caller.member() && caller.administrator(),
                time.instant());
    }

    public Audience audience(Facts caller, UUID id) {
        var parent = access(caller, id);
        if (parent == null || !parent.readable() || memberships.executing(id))
            return Audience.HIDDEN;
        if (caller.member()
                && (caller.administrator()
                        || parent.owner()
                        || parent.member()
                        || parent.project().visibility().equals("MEMBER_VISIBLE")))
            return Audience.MEMBER;
        return parent.project().visitorAdmission() ? Audience.CHECK_VISITOR : Audience.HIDDEN;
    }

    public AnnouncementManagement announcementManagement(Facts caller, UUID id) {
        var parent = access(caller, id);
        if (parent == null || !parent.readable()) return null;
        return new AnnouncementManagement(
                parent.owner()
                        || parent.administrator()
                                && memberships.delegated(id, "project.announcement.manage"),
                parent.authorityUntil());
    }

    /** A second, current read after audience checks. Visibility alone never gives a vote. */
    public boolean activeParticipant(Facts caller, UUID id) {
        var parent = access(caller, id);
        return caller.member()
                && parent != null
                && parent.member()
                && !parent.suspended()
                && parent.project().lifecycle().equals("ACTIVE");
    }

    public List<UUID> owners(UUID id) {
        return memberships.owners(id);
    }
}
