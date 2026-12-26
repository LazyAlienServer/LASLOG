package org.las.log.platform.notification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Publishes and acknowledges a bounded set of new intents in the owner's source transaction. */
public final class ImmediateInbox {
    public record Intent(UUID eventId, UUID recipient, String kind) {}

    private final NotificationMapper inbox;

    public ImmediateInbox(NotificationMapper inbox) {
        this.inbox = inbox;
    }

    public void deliver(List<Intent> notices, Instant at) {
        int size = notices.size();
        if (size < 1
                || size > 100
                || !TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalArgumentException(
                    "Expected a bounded notification batch inside its source transaction");
        var intents = new ArrayList<NotificationMapper.Pending>(size);
        var rows = new ArrayList<NotificationMapper.Outgoing>(size);
        for (var notice : notices) {
            if (!NotificationDelivery.validKind(notice.kind()))
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var intent =
                    new NotificationMapper.Pending(
                            notice.eventId(), notice.recipient(), notice.kind(), at);
            intents.add(intent);
            rows.add(new NotificationMapper.Outgoing(BusinessIds.at(at), intent));
        }
        if (inbox.publishBatch(intents) != size
                || inbox.putInbox(rows, at) != size
                || inbox.acknowledge(intents) != size)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
