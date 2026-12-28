package org.las.log.platform.notification;

import java.time.Instant;
import java.util.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Groups only this recipient's selected notices; the delivery worker never calls an owner. */
public final class NoticeContexts {
    public enum Family {
        PROJECT,
        WORK,
        ENTRY,
        SERVER,
        ANNOUNCEMENT,
        POLL
    }

    public record Card(
            UUID id,
            UUID eventId,
            String kind,
            Instant createdAt,
            Instant readAt,
            PlatformNotificationService.Reminder reminder,
            NoticeContext context) {}

    public record Page(List<Card> items, boolean hasMore) {}

    private final PlatformNotificationService inbox;
    private final Map<Family, NoticeContext.Reader> readers;
    private final TimeAuthority time;

    public NoticeContexts(
            PlatformNotificationService inbox,
            Map<Family, NoticeContext.Reader> readers,
            TimeAuthority time) {
        this.inbox = inbox;
        this.readers = Map.copyOf(readers);
        this.time = time;
    }

    public Page page(EntryActor actor, PlatformNotificationService.Filters filter) {
        return inbox.projectInbox(
                actor,
                filter,
                (viewer, page, at) -> {
                    var batches = new EnumMap<Family, List<NoticeContext.Reference>>(Family.class);
                    for (var row : page.items()) {
                        var family = actionable(row.kind());
                        if (family != null)
                            batches.computeIfAbsent(family, ignored -> new ArrayList<>())
                                    .add(new NoticeContext.Reference(row.eventId(), row.kind()));
                    }
                    if (batches.isEmpty())
                        return new Page(
                                page.items().stream().map(row -> card(row, null)).toList(),
                                page.hasMore());
                    var contexts = new HashMap<UUID, NoticeContext>();
                    batches.forEach(
                            (family, references) -> {
                                for (var reference : references)
                                    contexts.put(reference.event(), NoticeContext.missing());
                                for (var match : readers.get(family).read(viewer, references, at)) {
                                    if (family == Family.ANNOUNCEMENT
                                            && match.state() == NoticeContext.State.AVAILABLE)
                                        contexts.remove(match.event());
                                    else contexts.put(match.event(), current(match, at));
                                }
                            });
                    return new Page(
                            page.items().stream()
                                    .map(row -> card(row, contexts.get(row.eventId())))
                                    .toList(),
                            page.hasMore());
                });
    }

    public NoticeContext open(EntryActor actor, UUID id) {
        return inbox.projectNotice(
                actor,
                id,
                (viewer, page, at) -> {
                    var row = page.items().getFirst();
                    var family = actionable(row.kind());
                    if (family == null) family = ordinary(row.kind());
                    if (family == null) return NoticeContext.unknown();
                    var found =
                            readers.get(family)
                                    .read(
                                            viewer,
                                            List.of(
                                                    new NoticeContext.Reference(
                                                            row.eventId(), row.kind())),
                                            at);
                    return found.isEmpty()
                            ? NoticeContext.missing()
                            : current(found.getFirst(), at);
                });
    }

    private NoticeContext current(NoticeContext.Match match, Instant at) {
        if (match.deadline() != null && match.deadline().isAfter(at)) time.before(match.deadline());
        if (match.authorityUntil() != null) time.before(match.authorityUntil());
        return match.view();
    }

    private static Card card(PlatformNotificationService.Notice row, NoticeContext context) {
        return new Card(
                row.id(),
                row.eventId(),
                row.kind(),
                row.createdAt(),
                row.readAt(),
                row.reminder(),
                context);
    }

    private static Family actionable(String kind) {
        return switch (kind) {
            case "INVITATION_ISSUED",
                    "PROJECT_MEMBER_INVITATION_ISSUED",
                    "OWNER_PROPOSE",
                    "PROJECT_TASK_ASSIGNED" ->
                    Family.PROJECT;
            case "WORK_ATTRIBUTION_REQUESTED", "PLATFORM_WORK_ATTRIBUTION_REQUESTED" -> Family.WORK;
            case "INVITATION_BUNDLE_CONSENT_STALE" -> Family.ENTRY;
            case "WHITELIST_APPLICATION_SUBMITTED" -> Family.SERVER;
            case "ANNOUNCEMENT_PUBLISH", "ANNOUNCEMENT_CORRECT" -> Family.ANNOUNCEMENT;
            case "POLL_OPEN" -> Family.POLL;
            default -> null;
        };
    }

    private static Family ordinary(String kind) {
        return switch (kind) {
            case "PROJECT_TASK_COMPLETED",
                    "PROJECT_TASK_UNASSIGNED",
                    "PROJECT_TASK_CLAIMED",
                    "PROJECT_TASK_DEADLINE_CHANGED",
                    "PROJECT_TASK_BLOCKED",
                    "PROJECT_TASK_REOPENED",
                    "PROJECT_COMPLETED",
                    "PROJECT_POST_PINNED",
                    "PROJECT_PROGRESS_STAGE_MARKED",
                    "PROJECT_READY_TO_COMPLETE",
                    "PROJECT_MILESTONE_READY_TO_COMPLETE",
                    "OWNER_APPROVE",
                    "OWNER_REJECT",
                    "INVITATION_ACCEPTED",
                    "INVITATION_DECLINED",
                    "INVITATION_REVOKED" ->
                    Family.PROJECT;
            case "WHITELIST_APPLICATION_REVIEWED", "WHITELIST_APPLICATION_ENDED" -> Family.SERVER;
            case "WORK_PUBLISHED",
                    "PROJECT_WORK_FIRST_PUBLISHED",
                    "WORK_MENTIONED",
                    "WORK_ATTRIBUTION_ACCEPTED",
                    "WORK_ATTRIBUTION_REJECTED" ->
                    Family.WORK;
            case "ANNOUNCEMENT_MENTIONED" -> Family.ANNOUNCEMENT;
            case "POLL_CLOSE",
                    "POLL_EXTEND",
                    "POLL_CANCEL",
                    "POLL_DEADLINE_CLOSED",
                    "POLL_MENTIONED" ->
                    Family.POLL;
            case "INVITATION_BUNDLE_APPLIED", "INVITATION_REDEEMED" -> Family.ENTRY;
            default -> null;
        };
    }
}
