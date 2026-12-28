package org.las.log.platform.audit;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** A failed disclosure transaction cannot erase the exact attempted evidence access. */
public final class ContentInvestigationAudit {
    private final InvestigationAccessMapper evidence;
    private final EntryMapper entry;
    private final TimeAuthority time;
    private final TransactionTemplate denied;

    public ContentInvestigationAudit(
            InvestigationAccessMapper evidence,
            EntryMapper entry,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        this.evidence = evidence;
        this.entry = entry;
        this.time = time;
        denied = new TransactionTemplate(transactions);
        denied.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T attempt(
            EntryActor actor,
            String kind,
            UUID resource,
            UUID subject,
            UUID file,
            String reason,
            String request,
            Supplier<T> operation) {
        try {
            return operation.get();
        } catch (RuntimeException failure) {
            ApiErrorCode code =
                    failure instanceof ApiException api
                            ? api.code()
                            : failure instanceof SsoStateUnavailableException
                                    ? ApiErrorCode.SSO_STATE_UNAVAILABLE
                                    : failure instanceof SecurityStateException
                                            ? ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE
                                            : ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE;
            denied.executeWithoutResult(
                    status -> {
                        var principal = entry.findPrincipal(actor.issuer(), actor.subject());
                        record(
                                actor,
                                principal == null ? null : principal.id(),
                                kind,
                                resource,
                                subject,
                                file,
                                reason,
                                code.status() >= 500 ? "UNAVAILABLE" : "DENIED",
                                code.publicCode(),
                                request,
                                time.instant().truncatedTo(ChronoUnit.MICROS));
                    });
            if (failure instanceof ApiException
                    || failure instanceof SsoStateUnavailableException
                    || failure instanceof SecurityStateException
                    || failure instanceof DataAccessException) throw failure;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public void success(
            EntryActor actor,
            UUID principal,
            String kind,
            UUID resource,
            UUID subject,
            UUID file,
            String reason,
            String request,
            Instant at) {
        record(
                actor,
                principal,
                kind,
                resource,
                subject,
                file,
                reason,
                "SUCCEEDED",
                "SECURITY_INVESTIGATION",
                request,
                at);
    }

    private static void required(int affected) {
        if (affected != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private void record(
            EntryActor actor,
            UUID principal,
            String kind,
            UUID resource,
            UUID subject,
            UUID file,
            String reason,
            String outcome,
            String code,
            String request,
            Instant at) {
        UUID event = BusinessIds.at(at);
        Instant retainUntil = at.atOffset(java.time.ZoneOffset.UTC).plusYears(2).toInstant();
        String action;
        if (kind.equals("POLL")) {
            action = "POLL_PROTECTED_INVESTIGATED";
            required(
                    evidence.access(
                            event,
                            resource,
                            principal,
                            subject,
                            reason,
                            outcome,
                            at,
                            retainUntil,
                            actor.issuer(),
                            actor.subject()));
        } else {
            action =
                    file == null
                            ? "ANNOUNCEMENT_HISTORY_INVESTIGATED"
                            : "ANNOUNCEMENT_HISTORY_FILE_READ";
            required(
                    evidence.announcementAccess(
                            event,
                            resource,
                            subject,
                            file,
                            principal,
                            actor.issuer(),
                            actor.subject(),
                            reason,
                            outcome,
                            at,
                            retainUntil));
        }
        required(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                action,
                                resource,
                                outcome,
                                code,
                                null,
                                null,
                                request,
                                at,
                                retainUntil)));
    }
}
