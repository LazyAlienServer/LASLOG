package org.las.log.project;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;

/** Public business milestones and their separate, mandatory security evidence and intents. */
public final class ProjectActivityEvents {
    private static final int RECIPIENT_BATCH = 256;

    private final ProjectActivityMapper mapper;
    private final PlatformJournal journal;

    public ProjectActivityEvents(ProjectActivityMapper mapper, PlatformJournal journal) {
        this.mapper = mapper;
        this.journal = journal;
    }

    boolean projectState(
            EntryActor actor,
            UUID project,
            String before,
            String after,
            UUID audit,
            UUID completionId,
            Instant at) {
        if (after.equals("COMPLETED")) {
            ProjectTaskAccess.require(
                    mapper.event(
                            project,
                            BusinessIds.at(at),
                            "PROJECT_COMPLETED",
                            null,
                            completionId,
                            at));
            return notify(actor, project, audit, "PROJECT_COMPLETED", at);
        }
        if (before.equals("PREPARING") && after.equals("IN_PROGRESS")) {
            event(project, null, "PROJECT_STARTED", at);
        }
        return false;
    }

    List<UUID> progressCompleted(
            EntryActor actor, UUID project, UUID progress, boolean engineering, Instant at) {
        event(project, progress, engineering ? "STAGE_COMPLETED" : "MILESTONE_COMPLETED", at);
        return mapper.recipients(project, actor.issuer());
    }

    public void workFirstPublished(
            EntryActor actor, UUID project, UUID work, String request, Instant at) {
        important(actor, project, work, "PROJECT_WORK_FIRST_PUBLISHED", request, at);
    }

    private void event(UUID project, UUID progress, String kind, Instant at) {
        ProjectTaskAccess.require(
                mapper.event(project, BusinessIds.at(at), kind, progress, null, at));
    }

    private void important(
            EntryActor actor, UUID project, UUID target, String kind, String request, Instant at) {
        UUID event = BusinessIds.at(at);
        ProjectTaskAccess.require(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                kind,
                                target,
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        notify(actor, project, event, kind, at);
    }

    boolean notify(EntryActor actor, UUID project, UUID event, String kind, Instant at) {
        var recipients = mapper.recipients(project, actor.issuer());
        if (recipients.isEmpty()) return false;
        int size = recipients.size();
        for (int start = 0; start < size; ) {
            int end = start + Math.min(RECIPIENT_BATCH, size - start);
            if (journal.publishToRecipients(event, recipients.subList(start, end), kind, at)
                    != end - start) ProjectTaskAccess.unavailable();
            start = end;
        }
        if (!recipients.equals(mapper.recipients(project, actor.issuer()))) {
            ProjectTaskAccess.conflict();
        }
        return true;
    }

    static Instant retain(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }
}
