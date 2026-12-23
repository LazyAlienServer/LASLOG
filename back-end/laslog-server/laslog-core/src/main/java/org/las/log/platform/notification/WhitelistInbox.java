package org.las.log.platform.notification;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.infrastructure.NotificationMapper;

/** Joined to the caller's locked reminder transaction, including its final support recheck. */
public final class WhitelistInbox {
    private final EntryMapper entry;
    private final NotificationMapper inbox;

    public WhitelistInbox(EntryMapper entry, NotificationMapper inbox) {
        this.entry = entry;
        this.inbox = inbox;
    }

    public boolean enabled(UUID principal) {
        var preference = inbox.preference(principal);
        return preference == null || preference.whitelistRemindersEnabled();
    }

    public void deliver(UUID event, UUID recipient, int stageDays, Instant time) {
        String kind = "WHITELIST_SUPPORT_EXPIRING_" + stageDays + "D";
        if (entry.notify(event, recipient, kind, time) != 1
                || inbox.insert(
                                new NotificationMapper.Notice(
                                        BusinessIds.at(time), event, kind, time, null),
                                recipient)
                        != 1
                || inbox.deliver(event, recipient) != 1
                || inbox.anchor(event, recipient, time) != 1) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
}
