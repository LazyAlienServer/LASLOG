package org.las.log.poll;

import java.util.*;
import java.util.function.Predicate;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;

/** Builds a page inside the owner's existing read transaction, after per-resource authorization. */
final class PollPageQuery {
    private final PollMapper polls;
    private final PollAuthority authority;
    private final ProtectedCursor cursors;

    PollPageQuery(PollMapper polls, PollAuthority authority, ProtectedCursor cursors) {
        this.polls = polls;
        this.authority = authority;
        this.cursors = cursors;
    }

    PollService.Page<PollService.Detail> page(
            ProtectedCursor.Context binding,
            ProtectedCursor.Page page,
            List<PollMapper.Row> candidates,
            Predicate<PollMapper.Row> visible) {
        var window =
                VisibleWindow.select(candidates, binding.limit(), visible, PollMapper.Row::pollId);
        return new PollService.Page<>(details(window.rows()), window.next(cursors, binding, page));
    }

    List<PollService.Detail> details(List<PollMapper.Row> rows) {
        if (rows.isEmpty()) return List.of();
        var options = new HashMap<UUID, List<PollMapper.Option>>();
        var tracked = new HashSet<UUID>();
        for (var option : polls.pageOptions(rows)) {
            if (option.referenceContent()) tracked.add(option.pollId());
            var list = options.computeIfAbsent(option.pollId(), ignored -> new ArrayList<>());
            if (option.optionId() != null)
                list.add(
                        new PollMapper.Option(
                                option.optionId(), option.label(), option.position()));
        }
        var result = new ArrayList<PollService.Detail>(rows.size());
        for (var row : rows) {
            var list = options.get(row.pollId());
            // A missing version is not a poll with zero choices.
            if (list == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var effective = authority.effective(row);
            result.add(
                    PollService.readerDetail(
                            effective,
                            List.copyOf(list),
                            effective.state(),
                            tracked.contains(row.pollId())));
        }
        return List.copyOf(result);
    }
}
