package org.las.log.server;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A rejected whitelist command must leave evidence even when its business transaction rolls back.
 */
final class WhitelistMutationAudit {
    private final String action;
    private final PlatformJournal journal;
    private final Clock clock;
    private final TransactionTemplate auditTx;

    WhitelistMutationAudit(
            String action,
            PlatformJournal journal,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.action = action;
        this.journal = journal;
        this.clock = clock;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    <T> T attempt(EntryActor actor, UUID target, String requestId, Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException denied) {
            failure(actor, target, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (SecurityStateException expired) {
            failure(actor, target, requestId, "DENIED", "SESSION_EXPIRED");
            throw expired;
        } catch (RuntimeException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failure(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        try {
            auditTx.executeWithoutResult(
                    status -> {
                        var time = clock.instant().truncatedTo(ChronoUnit.MICROS);
                        int recorded =
                                journal.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                action,
                                                target,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.plus(90, ChronoUnit.DAYS)));
                        if (recorded != 1)
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
}
