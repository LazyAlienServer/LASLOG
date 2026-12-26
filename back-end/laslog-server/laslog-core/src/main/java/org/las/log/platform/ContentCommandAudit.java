package org.las.log.platform;

import static org.las.log.api.ContentCommandChecks.required;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Denied or unavailable content mutations are audited after the owning transaction fails. */
public final class ContentCommandAudit {
    private final PlatformJournal journal;
    private final TimeAuthority time;
    private final TransactionTemplate failureTx;

    public ContentCommandAudit(
            PlatformJournal journal, TimeAuthority time, PlatformTransactionManager transactions) {
        this.journal = journal;
        this.time = time;
        failureTx = new TransactionTemplate(transactions);
        failureTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T mutation(
            EntryActor actor,
            UUID target,
            String action,
            String request,
            Supplier<T> operation) {
        try {
            return operation.get();
        } catch (ApiException failure) {
            failed(actor, target, action, request, failure.code());
            throw failure;
        } catch (SsoStateUnavailableException failure) {
            failed(actor, target, action, request, ApiErrorCode.SSO_STATE_UNAVAILABLE);
            throw failure;
        } catch (SecurityStateException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
            throw failure;
        } catch (DataAccessException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            throw failure;
        } catch (RuntimeException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failed(
            EntryActor actor,
            UUID target,
            String action,
            String request,
            ApiErrorCode code) {
        failureTx.executeWithoutResult(
                status -> {
                    Instant at = time.instant().truncatedTo(ChronoUnit.MICROS);
                    required(
                            journal.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            actor.issuer(),
                                            actor.subject(),
                                            action,
                                            target,
                                            code.status() >= 500 ? "UNAVAILABLE" : "DENIED",
                                            code.publicCode(),
                                            null,
                                            null,
                                            request,
                                            at,
                                            retain(at))));
                });
    }

    public static Instant retain(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }
}
