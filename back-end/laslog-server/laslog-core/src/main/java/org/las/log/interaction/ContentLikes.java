package org.las.log.interaction;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Persistence and coalescing only. Resource owners authorize and lock the target first. */
@Service
public final class ContentLikes {
    public enum Kind {
        WORK,
        PROJECT_POST
    }

    public record State(String count, boolean likedByMe, boolean canLike, boolean canSeePeople) {}

    public record Person(UUID principalId, String displayName, String handle, Instant likedAt) {}

    public record People(List<Person> items, String nextCursor) {}

    public record Window(UUID targetId, Kind kind, Instant start) {}

    public record RecentLiker(String displayName, String handle) {}

    public record NoticeSummary(
            String currentCount, String windowCount, List<RecentLiker> recentLikers) {}

    private final ContentLikeMapper mapper;
    private final PlatformJournal journal;

    ContentLikes(ContentLikeMapper mapper, PlatformJournal journal) {
        this.mapper = mapper;
        this.journal = journal;
    }

    public Map<UUID, State> batch(
            Kind kind, List<UUID> ids, UUID viewer, boolean allowed, boolean canSeePeople) {
        transaction();
        if (ids.isEmpty()) return Map.of();
        var result = new HashMap<UUID, State>();
        for (var row : mapper.counts(kind, ids, viewer)) {
            result.put(
                    row.id(),
                    new State(Long.toString(row.count()), row.liked(), allowed, canSeePeople));
        }
        return result;
    }

    public static State forTarget(
            Map<UUID, State> states, UUID id, boolean allowed, boolean canSeePeople) {
        var state = states.get(id);
        return state == null
                ? new State("0", false, allowed, canSeePeople)
                : state.canLike() == allowed
                        ? state
                        : new State(state.count(), state.likedByMe(), allowed, canSeePeople);
    }

    public State state(Kind kind, UUID id, UUID viewer, boolean allowed, boolean canSeePeople) {
        return forTarget(
                batch(kind, List.of(id), viewer, allowed, canSeePeople), id, allowed, canSeePeople);
    }

    public State desired(
            Kind kind,
            UUID id,
            EntryActor actor,
            UUID liker,
            boolean liked,
            Instant at,
            String request,
            Supplier<List<UUID>> currentCreators) {
        transaction();
        if (liked && mapper.like(kind, id, liker, at) == 1) {
            var recipients = currentCreators.get();
            Instant start = at.truncatedTo(ChronoUnit.HOURS);
            for (UUID recipient : recipients) {
                if (recipient.equals(liker)) continue;
                UUID event = BusinessIds.at(at);
                if (mapper.window(kind, id, recipient, start, event) == 0) continue;
                String notice = kind == Kind.WORK ? "WORK_LIKES" : "PROJECT_POST_LIKES";
                require(
                        journal.audit(
                                new PlatformJournal.Audit(
                                        event,
                                        actor.issuer(),
                                        actor.subject(),
                                        notice,
                                        id,
                                        "SUCCEEDED",
                                        "LIKE_WINDOW_STARTED",
                                        null,
                                        null,
                                        request,
                                        at,
                                        at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
                require(journal.publish(event, recipient, notice, at));
            }
            if (!recipients.isEmpty() && !recipients.equals(currentCreators.get())) {
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            }
        } else if (!liked) {
            mapper.unlike(kind, id, liker);
        }
        return state(kind, id, liker, true, true);
    }

    public People people(
            Kind kind,
            UUID id,
            ProtectedCursor.Context binding,
            PageParameters params,
            ProtectedCursor cursors) {
        transaction();
        var page =
                params.cursor() == null
                        ? cursors.first(binding)
                        : cursors.read(binding, params.cursor());
        Instant before = page.lastTime() == null ? null : Instant.parse(page.lastTime());
        var rows = mapper.people(kind, id, before, page.lastId(), params.limit() + 1);
        if (rows.size() <= params.limit()) return new People(rows, null);
        var items = List.copyOf(rows.subList(0, params.limit()));
        var tail = items.getLast();
        return new People(
                items, cursors.next(binding, page, tail.likedAt().toString(), tail.principalId()));
    }

    public Window window(UUID event, UUID recipient) {
        transaction();
        return mapper.windowFor(event, recipient);
    }

    public NoticeSummary noticeSummary(Window window, UUID recipient, boolean mayListPeople) {
        transaction();
        var counts =
                mapper.noticeCounts(
                        window.kind(),
                        window.targetId(),
                        recipient,
                        window.start(),
                        window.start().plus(1, ChronoUnit.HOURS));
        return new NoticeSummary(
                Long.toString(counts.currentCount()),
                Long.toString(counts.windowCount()),
                mayListPeople
                        ? mapper.recentLikers(window.kind(), window.targetId(), recipient)
                        : List.of());
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void transaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
}
