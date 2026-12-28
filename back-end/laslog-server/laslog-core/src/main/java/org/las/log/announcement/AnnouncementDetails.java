package org.las.log.announcement;

import static org.las.log.announcement.AnnouncementAuthority.scopeId;

import java.util.*;
import org.las.log.announcement.AnnouncementService.Detail;
import org.las.log.api.*;

/** Assemble the same representation for the detail, page and conditional-write paths. */
final class AnnouncementDetails {
    private final AnnouncementMapper mapper;
    private final AnnouncementAuthority authority;

    AnnouncementDetails(AnnouncementMapper mapper, AnnouncementAuthority authority) {
        this.mapper = mapper;
        this.authority = authority;
    }

    Detail view(AnnouncementMapper.Row row) {
        String state = authority.effectiveState(row);
        if (state.equals("WITHDRAWN")) return detail(row, state, null, null, false);
        var entries = mapper.pageTexts(List.of(row));
        if (entries.size() != 1)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return fromPageText(row, state, entries.getFirst());
    }

    List<Detail> page(List<AnnouncementMapper.Row> rows) {
        if (rows.isEmpty()) return List.of();
        var text = new HashMap<UUID, AnnouncementMapper.PageText>();
        if (rows.stream().anyMatch(row -> !row.state().equals("WITHDRAWN"))) {
            for (var entry : mapper.pageTexts(rows)) text.put(entry.announcementId(), entry);
        }
        var results = new ArrayList<Detail>(rows.size());
        for (var row : rows) {
            String state = authority.effectiveState(row);
            if (state.equals("WITHDRAWN")) {
                results.add(detail(row, state, null, null, false));
                continue;
            }
            results.add(fromPageText(row, state, text.get(row.announcementId())));
        }
        return List.copyOf(results);
    }

    private static Detail fromPageText(
            AnnouncementMapper.Row row, String state, AnnouncementMapper.PageText entry) {
        if (entry == null || entry.title() == null || entry.body() == null)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return detail(row, state, entry.title(), entry.body(), entry.referenceContent());
    }

    private static Detail detail(
            AnnouncementMapper.Row row, String state, String title, String body, boolean tracked) {
        return new Detail(
                row.announcementId(),
                row.scopeKind(),
                scopeId(row),
                state,
                row.priority(),
                row.requiresAck(),
                row.visitorAdmission(),
                row.expiresAt(),
                state.equals("PUBLISHED") ? row.pinPosition() : null,
                Long.toString(row.version()),
                state.equals("WITHDRAWN") ? null : row.currentRevision(),
                title,
                body,
                row.updatedAt(),
                row.withdrawnAt(),
                row.withdrawalExplanation(),
                tracked);
    }
}
