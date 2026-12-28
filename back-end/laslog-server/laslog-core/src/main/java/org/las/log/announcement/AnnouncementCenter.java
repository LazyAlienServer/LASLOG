package org.las.log.announcement;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.bulletin.BulletinQuery;

public final class AnnouncementCenter {
    private static final Set<String> STATES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED", "WITHDRAWN");
    private static final Set<String> PRIORITIES = Set.of("NORMAL", "IMPORTANT", "URGENT");

    private AnnouncementCenter() {}

    static void validateFilters(BulletinQuery query) {
        if (query.state() != null && !STATES.contains(query.state())
                || query.priority() != null && !PRIORITIES.contains(query.priority()))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
    }

    public record Confirmation(UUID revisionId, long eligible, long confirmed, long pending) {}

    public record SearchHit(
            UUID id,
            String title,
            String summary,
            String scopeKind,
            String scopeName,
            Instant publishedAt,
            int rank) {}

    record SearchRow(
            UUID id,
            String title,
            String summary,
            String scopeKind,
            String scopeName,
            Instant publishedAt,
            int rank,
            Instant validUntil) {
        SearchHit hit() {
            return new SearchHit(id, title, summary, scopeKind, scopeName, publishedAt, rank);
        }
    }

    public record ConfirmationProjection(
            UUID revisionId, long eligible, long confirmed, Instant validUntil) {
        Confirmation view() {
            return new Confirmation(revisionId, eligible, confirmed, eligible - confirmed);
        }
    }

    record AudiencePerson(
            UUID principalId,
            boolean acknowledged,
            Instant acknowledgedAt,
            String handle,
            String displayName,
            boolean hasAvatar,
            String kind,
            Instant validUntil) {
        AnnouncementAcknowledgementRow view() {
            return new AnnouncementAcknowledgementRow(
                    principalId,
                    acknowledged,
                    acknowledgedAt,
                    handle,
                    displayName,
                    hasAvatar,
                    kind);
        }
    }

    public record Item(
            UUID id,
            String scopeKind,
            UUID scopeId,
            String scopeName,
            String title,
            String state,
            String priority,
            Integer pinPosition,
            Instant updatedAt,
            Confirmation confirmation) {}

    record Row(
            UUID id,
            String scopeKind,
            UUID scopeId,
            String scopeName,
            String title,
            String state,
            String priority,
            Integer pinPosition,
            Instant updatedAt,
            UUID confirmationRevision,
            Long eligible,
            Long confirmed,
            Long version,
            long total,
            Instant validUntil)
            implements BulletinQuery.Row<Item> {
        @Override
        public Item item() {
            return new Item(
                    id,
                    scopeKind,
                    scopeId,
                    scopeName,
                    title,
                    state,
                    priority,
                    pinPosition,
                    updatedAt,
                    confirmationRevision == null
                            ? null
                            : new Confirmation(
                                    confirmationRevision,
                                    eligible,
                                    confirmed,
                                    eligible - confirmed));
        }
    }
}
