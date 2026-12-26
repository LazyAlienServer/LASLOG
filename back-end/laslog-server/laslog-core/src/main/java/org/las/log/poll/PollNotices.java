package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.unavailable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.platform.PlatformJournal;

final class PollNotices {
    private static final int BATCH_SIZE = 256;

    private PollNotices() {}

    // The shared platform gate excludes retention, and the poll lock pins ballot membership.
    static void participants(
            PollMapper polls,
            PlatformJournal journal,
            UUID poll,
            UUID event,
            String kind,
            Instant at) {
        UUID after = null;
        while (true) {
            var recipients = polls.participants(poll, after, BATCH_SIZE);
            publish(journal, event, recipients, kind, at);
            if (recipients.size() < BATCH_SIZE) return;
            after = recipients.getLast();
        }
    }

    static void publish(
            PlatformJournal journal, UUID event, List<UUID> recipients, String kind, Instant at) {
        for (int start = 0; start < recipients.size(); ) {
            int end = start + Math.min(BATCH_SIZE, recipients.size() - start);
            if (journal.publishToRecipients(event, recipients.subList(start, end), kind, at)
                    != end - start) unavailable();
            start = end;
        }
    }
}
