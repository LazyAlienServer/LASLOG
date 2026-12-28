package org.las.log.platform.retention;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.retention.infrastructure.AuditTrailMapper;
import org.las.log.time.TimeAuthority;

/**
 * A bounded current view of retained ordinary central events, separate from CSV and investigations.
 */
public final class AuditTrailRead {
    public enum Module {
        PLATFORM,
        SERVER,
        PROJECT,
        WORK,
        ANNOUNCEMENT,
        POLL,
        GATEWAY,
        DELIVERY,
        OTHER
    }

    public enum TargetKind {
        MEMBER,
        SERVER,
        PROJECT,
        WORK,
        ANNOUNCEMENT,
        POLL
    }

    public enum Outcome {
        SUCCEEDED,
        DENIED,
        UNAVAILABLE
    }

    public enum ActorKind {
        HUMAN,
        SYSTEM
    }

    public record Target(TargetKind kind, UUID id) {}

    public record Event(
            UUID id,
            Instant occurredAt,
            ActorKind actorKind,
            UUID actorId,
            Module module,
            String action,
            Outcome outcome,
            Target target) {}

    public record Detail(Event event, String requestId) {}

    public record Page(List<Event> items, String nextCursor) {}

    public record RecentEvent(
            UUID id, Instant occurredAt, Module module, String action, Outcome outcome) {}

    /**
     * Internal read result; a combining caller must honor its retention deadline before returning.
     */
    public record Recent(List<RecentEvent> items, boolean limited, Instant retainUntil) {}

    public record Query(
            Instant fromAt,
            Instant untilAt,
            UUID actorId,
            ActorKind actorKind,
            Module module,
            String action,
            Outcome outcome,
            TargetKind targetKind,
            UUID targetId,
            int limit,
            String cursor) {}

    private static final int MAX_CANDIDATES = 512;
    private static final Pattern ACTION = Pattern.compile("[A-Z][A-Z0-9_]{1,47}");
    private static final Pattern RESTRICTED =
            Pattern.compile(
                    "INVESTIGAT|PROTECTED|NETWORK_SOURCE|ANNOUNCEMENT_HISTORY|POLL_(BALLOT|VOTE)|ANNOUNCEMENT_ACKNOWLEDGED|HOST_RECOVERY");
    private static final Pattern REQUEST_ID =
            Pattern.compile("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}");
    // Only actions whose central writer stores this exact primary component ID get a link/filter
    // target.
    private static final Map<String, TargetKind> RESOURCE_ACTIONS =
            Map.ofEntries(
                    Map.entry("ADMINISTRATOR_APPOINT", TargetKind.MEMBER),
                    Map.entry("ADMINISTRATOR_REVOKE", TargetKind.MEMBER),
                    Map.entry("ADMINISTRATOR_CHANGE_ATTEMPT", TargetKind.MEMBER),
                    Map.entry("PLATFORM_SUSPEND", TargetKind.MEMBER),
                    Map.entry("PLATFORM_ACCESS_CHANGE_ATTEMPT", TargetKind.MEMBER),
                    Map.entry("PLATFORM_RESTORE_ACCESS", TargetKind.MEMBER),
                    Map.entry("PLATFORM_DEMOTE", TargetKind.MEMBER),
                    Map.entry("SERVER_ARCHIVED", TargetKind.SERVER),
                    Map.entry("SERVER_RESTORED", TargetKind.SERVER),
                    Map.entry("PROJECT_ARCHIVED", TargetKind.PROJECT),
                    Map.entry("PROJECT_RESTORED", TargetKind.PROJECT),
                    Map.entry("PROJECT_VISIBILITY_CHANGED", TargetKind.PROJECT),
                    Map.entry("WORK_PUBLISHED", TargetKind.WORK),
                    Map.entry("WORK_ARCHIVED", TargetKind.WORK),
                    Map.entry("WORK_CREATED", TargetKind.WORK),
                    Map.entry("WORK_CONTENT_UPDATED", TargetKind.WORK),
                    Map.entry("WORK_VISIBILITY_CHANGED", TargetKind.WORK),
                    Map.entry("ANNOUNCEMENT_PUBLISH", TargetKind.ANNOUNCEMENT),
                    Map.entry("ANNOUNCEMENT_WITHDRAW", TargetKind.ANNOUNCEMENT),
                    Map.entry("ANNOUNCEMENT_PIN_CHANGED", TargetKind.ANNOUNCEMENT),
                    Map.entry("POLL_CREATED", TargetKind.POLL),
                    Map.entry("POLL_OPEN", TargetKind.POLL),
                    Map.entry("POLL_CLOSE", TargetKind.POLL),
                    Map.entry("POLL_CANCEL", TargetKind.POLL),
                    Map.entry("POLL_EXTEND", TargetKind.POLL),
                    Map.entry("POLL_DRAFT_SAVED", TargetKind.POLL));

    private final ContentAccess access;
    private final AuditTrailMapper audit;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    public AuditTrailRead(
            ContentAccess access,
            AuditTrailMapper audit,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.access = access;
        this.audit = audit;
        this.cursors = cursors;
        this.time = time;
    }

    public Page page(EntryActor actor, Query query) {
        return qualified(
                actor,
                c -> {
                    Instant now = time.instant();
                    check(query, now);
                    var context =
                            new ProtectedCursor.Context(
                                    "ordinary-audit",
                                    c.caller().id(),
                                    actor.login().loginId(),
                                    actor.login().processGeneration(),
                                    query.targetKind() + ":" + query.targetId(),
                                    query.fromAt()
                                            + "|"
                                            + query.untilAt()
                                            + "|"
                                            + query.actorId()
                                            + "|"
                                            + query.actorKind()
                                            + "|"
                                            + query.module()
                                            + "|"
                                            + query.action()
                                            + "|"
                                            + query.outcome(),
                                    "NEWEST",
                                    query.limit());
                    var key =
                            query.cursor() == null
                                    ? cursors.first(context)
                                    : cursors.read(context, query.cursor());
                    var rows =
                            audit.window(
                                    new AuditTrailMapper.Window(
                                            query.fromAt(),
                                            query.untilAt(),
                                            query.action(),
                                            key.lastTime() == null
                                                    ? null
                                                    : Instant.parse(key.lastTime()),
                                            key.lastId(),
                                            MAX_CANDIDATES + 1));
                    var result = new ArrayList<Event>(query.limit());
                    Instant retainUntil = null;
                    int scanned = 0;
                    while (scanned < Math.min(rows.size(), MAX_CANDIDATES)
                            && result.size() < query.limit()) {
                        var row = rows.get(scanned++);
                        var event = retained(row, now);
                        if (event != null && matches(query, event)) {
                            if (retainUntil == null || row.retainUntil().isBefore(retainUntil))
                                retainUntil = row.retainUntil();
                            result.add(event);
                        }
                    }
                    if (retainUntil != null) time.before(retainUntil);
                    String next = null;
                    if (scanned < rows.size()) {
                        var last = rows.get(scanned - 1);
                        next =
                                cursors.next(
                                        context, key, last.occurredAt().toString(), last.eventId());
                    }
                    return new Page(List.copyOf(result), next);
                });
    }

    public Recent recent(EntryActor actor) {
        return qualified(
                actor,
                ignored -> {
                    var now = time.instant();
                    var items = new ArrayList<RecentEvent>(5);
                    Instant cutoff = null;
                    boolean limited;
                    try (var candidates =
                            audit.recent(now.minus(Duration.ofDays(31)), now, MAX_CANDIDATES + 1)) {
                        var rows = candidates.iterator();
                        int scanned = 0;
                        while (items.size() < 5 && scanned < MAX_CANDIDATES && rows.hasNext()) {
                            var row = rows.next();
                            scanned++;
                            if (!ordinary(row.action(), row.retainUntil(), now)) continue;
                            if (cutoff == null || row.retainUntil().isBefore(cutoff))
                                cutoff = row.retainUntil();
                            items.add(
                                    new RecentEvent(
                                            row.id(),
                                            row.occurredAt(),
                                            module(row.action()),
                                            row.action(),
                                            Outcome.valueOf(row.outcome())));
                        }
                        limited = items.size() < 5 && scanned == MAX_CANDIDATES && rows.hasNext();
                    } catch (IOException failure) {
                        throw new UncheckedIOException(failure);
                    }
                    if (cutoff != null) time.before(cutoff);
                    return new Recent(List.copyOf(items), limited, cutoff);
                });
    }

    public Detail detail(EntryActor actor, UUID id) {
        return qualified(
                actor,
                ignored -> {
                    var now = time.instant();
                    var row = audit.event(id, now);
                    var event = row == null ? null : retained(row, now);
                    if (event == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    time.before(row.retainUntil());
                    String request = row.requestId();
                    return new Detail(
                            event,
                            request != null && REQUEST_ID.matcher(request).matches()
                                    ? request
                                    : null);
                });
    }

    private <T> T qualified(EntryActor actor, Function<ContentAccess.Context, T> action) {
        return access.withCaller(
                actor,
                true,
                c -> {
                    if (!ContentAccess.platform(c))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return action.apply(c);
                });
    }

    private static void check(Query q, Instant now) {
        if (q.fromAt() == null
                || q.untilAt() == null
                || !q.fromAt().isBefore(q.untilAt())
                || q.untilAt().isAfter(now)
                || Duration.between(q.fromAt(), q.untilAt()).compareTo(Duration.ofDays(31)) > 0
                || q.limit() < 1
                || q.limit() > 50
                || (q.targetKind() == null) != (q.targetId() == null)
                || (q.actorKind() == ActorKind.SYSTEM && q.actorId() != null)
                || (q.action() != null
                        && (!ACTION.matcher(q.action()).matches()
                                || RESTRICTED.matcher(q.action()).find())))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static boolean ordinary(String action, Instant retainUntil, Instant now) {
        return now.isBefore(retainUntil)
                && ACTION.matcher(action).matches()
                && !RESTRICTED.matcher(action).find();
    }

    private static Event retained(AuditTrailMapper.Row row, Instant now) {
        if (!ordinary(row.action(), row.retainUntil(), now)) return null;
        String action = row.action();
        var known = RESOURCE_ACTIONS.get(action);
        return new Event(
                row.eventId(),
                row.occurredAt(),
                ActorKind.valueOf(row.actorKind()),
                row.actorId(),
                module(action),
                action,
                Outcome.valueOf(row.outcome()),
                known == null
                                || row.targetId() == null
                                || known == TargetKind.MEMBER && row.targetMemberSuppressed()
                        ? null
                        : new Target(known, row.targetId()));
    }

    private static boolean matches(Query q, Event e) {
        return (q.actorId() == null || q.actorId().equals(e.actorId()))
                && (q.actorKind() == null || q.actorKind() == e.actorKind())
                && (q.outcome() == null || q.outcome() == e.outcome())
                && (q.module() == null || q.module() == e.module())
                && (q.targetKind() == null
                        || e.target() != null
                                && q.targetKind() == e.target().kind()
                                && q.targetId().equals(e.target().id()));
    }

    private static Module module(String action) {
        if (action.startsWith("WORK_") || action.startsWith("PLATFORM_WORK_")) return Module.WORK;
        if (action.startsWith("SERVER_") || action.startsWith("WHITELIST_")) return Module.SERVER;
        if (action.startsWith("PROJECT_")) return Module.PROJECT;
        if (action.startsWith("ANNOUNCEMENT_")) return Module.ANNOUNCEMENT;
        if (action.startsWith("POLL_")) return Module.POLL;
        if (action.startsWith("GATEWAY_") || action.startsWith("MINECRAFT_")) return Module.GATEWAY;
        if (action.startsWith("NOTIFICATION_")) return Module.DELIVERY;
        if (action.startsWith("PLATFORM_")
                || action.startsWith("ADMINISTRATOR_")
                || action.startsWith("INVITATION_")) return Module.PLATFORM;
        return Module.OTHER;
    }
}
