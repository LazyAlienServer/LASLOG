package org.las.log.platform.notification;

import static org.las.log.api.ContentCommandChecks.required;
import static org.las.log.api.ContentCommandChecks.unavailable;

import java.util.List;
import org.las.log.api.BusinessIds;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.PlatformJournal;
import org.las.log.reference.ReferenceMentions;

/** Appends the audit and nonempty, prequalified audience in the source owner's transaction. */
public final class MentionNoticePublisher implements ReferenceMentions.NoticeWriter {
    private final PlatformJournal journal;

    public MentionNoticePublisher(PlatformJournal journal) {
        this.journal = journal;
    }

    @Override
    public void publish(ReferenceMentions.PublicationNotice notice) {
        var event = BusinessIds.at(notice.at());
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                notice.issuer(),
                                notice.actor(),
                                notice.kind(),
                                notice.source(),
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                notice.requestId(),
                                notice.at(),
                                ContentCommandAudit.retain(notice.at()))));
        var recipients = List.copyOf(notice.recipients());
        if (journal.publishToRecipients(event, recipients, notice.kind(), notice.at())
                != recipients.size()) unavailable();
    }
}
