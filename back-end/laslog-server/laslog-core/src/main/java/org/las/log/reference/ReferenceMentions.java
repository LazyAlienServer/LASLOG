package org.las.log.reference;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;

/** Never invoked by a draft save, preview, reference read, or inbox action. */
public final class ReferenceMentions {
    @FunctionalInterface
    public interface Audience {
        /** Source owner batches the recipients that may currently read the exact publication. */
        Set<UUID> readable(Set<UUID> requested);
    }

    /**
     * An exact bulletin owner qualifies current readers; a caller cannot choose a different owner
     * kind.
     */
    @FunctionalInterface
    public interface PublicationAudience {
        Set<UUID> readableRecipients(UUID source, Set<UUID> requested, String issuer, Instant at);
    }

    public record PublicationNotice(
            UUID source,
            String kind,
            String issuer,
            UUID actor,
            Set<UUID> recipients,
            String requestId,
            Instant at) {}

    @FunctionalInterface
    public interface NoticeWriter {
        /** Write audit and delivery intents inside the same owner transaction, or fail it. */
        void publish(PublicationNotice notice);
    }

    private final ReferenceMentionMapper history;
    private final ReferenceResolver resolver;
    private final NoticeWriter notices;

    public ReferenceMentions(
            ReferenceMentionMapper history, ReferenceResolver resolver, NoticeWriter notices) {
        this.history = history;
        this.resolver = resolver;
        this.notices = notices;
    }

    public List<ReferenceProjection> candidates(
            ResourceReader author, ReferenceSource source, String markdown, Audience audience) {
        return candidates(author, source, users(ReferenceDocuments.prepare(markdown)), audience);
    }

    public List<ReferenceProjection> candidates(
            ResourceReader author, ReferenceSource source, Set<UUID> users, Audience audience) {
        if (users.size() > 100) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var added = new LinkedHashSet<>(users);
        added.remove(author.id());
        if (added.isEmpty()) return List.of();
        for (var row : history.seen(source, added))
            if (row.included() || row.notified()) added.remove(row.id());
        if (added.isEmpty()) return List.of();
        added.retainAll(audience.readable(added));
        if (added.isEmpty()) return List.of();
        var readable = resolver.read(author, added.stream().map(ReferenceMentions::user).toList());
        var pinned = new LinkedHashSet<UUID>();
        for (var key : readable.keySet()) pinned.add(key.id());
        if (pinned.isEmpty()) return List.of();
        if (!pinned.equals(audience.readable(pinned)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return List.copyOf(readable.values());
    }

    /** Run under the source owner's locked, idempotent publication transaction. */
    public void publish(
            ResourceReader author,
            ReferenceSource source,
            ReferenceDocuments.Prepared prepared,
            List<UUID> requested,
            Audience audience,
            String requestId,
            Instant at) {
        var users = users(prepared);
        var selected = new LinkedHashSet<>(requested);
        if (selected.size() != requested.size() || !users.containsAll(selected))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (!selected.isEmpty()) {
            var permitted = candidates(author, source, selected, audience);
            if (permitted.size() != selected.size())
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
        history.clearUnsent(source, users);
        history.retireSent(source, users);
        if (!users.isEmpty()
                && history.include(
                                source,
                                users.stream()
                                        .map(
                                                id ->
                                                        new ReferenceMentionMapper.Mention(
                                                                id, selected.contains(id)))
                                        .toList())
                        != users.size()) unavailable();
        if (selected.isEmpty()) return;
        String kind =
                switch (source.field()) {
                    case WORK_BODY -> "WORK_MENTIONED";
                    case ANNOUNCEMENT_BODY -> "ANNOUNCEMENT_MENTIONED";
                    case POLL_DESCRIPTION -> "POLL_MENTIONED";
                    default -> throw new IllegalArgumentException("Unsupported mention source");
                };
        notices.publish(
                new PublicationNotice(
                        source.id(),
                        kind,
                        author.issuer(),
                        author.subject(),
                        selected,
                        requestId,
                        at));
    }

    private static ReferenceKey user(UUID id) {
        return new ReferenceKey(ReferenceKey.Kind.USER, id);
    }

    private static Set<UUID> users(ReferenceDocuments.Prepared prepared) {
        var users = new LinkedHashSet<UUID>();
        for (var target : prepared.targets())
            if (target.kind() == ReferenceKey.Kind.USER) users.add(target.id());
        return users;
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
