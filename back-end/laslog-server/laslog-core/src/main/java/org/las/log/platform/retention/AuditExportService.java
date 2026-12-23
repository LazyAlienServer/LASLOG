package org.las.log.platform.retention;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.retention.infrastructure.RetentionMapper;
import org.las.log.server.ServerText;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Buffered ordinary metadata only; no free-reason/business body, credential or investigation
 * export.
 */
public final class AuditExportService {
    public static final String HEADER =
            "eventId,occurredAt,actorKind,actorIssuer,actorSsoSubject,action,targetId,outcome\r\n";

    public record File(UUID id, byte[] bytes) {
        @Override
        public String toString() {
            return "AuditExportFile[REDACTED]";
        }
    }

    public record BusinessStatus(
            int endedYears, Instant completedAt, String dueFields, String protectedFields) {}

    public record Status(
            String policyVersion,
            int notificationDays,
            int historyDays,
            Instant sharedCompletedAt,
            Instant securityCompletedAt,
            Instant lastFailedAt,
            String legacyNotifications,
            String dueNotifications,
            String dueAudits,
            String pinnedAudits,
            String dueEndedSessions,
            String pinnedEndedSessions,
            BusinessStatus business) {}

    private final RetentionMapper mapper;
    private final EntryMapper entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public AuditExportService(
            RetentionMapper mapper,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.entry = entry;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Status status(EntryActor actor) {
        return browser(
                actor,
                false,
                () -> {
                    var row = mapper.status(now());
                    var business = mapper.businessStatus(now());
                    return new Status(
                            "w07-p1",
                            90,
                            90,
                            row.sharedAt(),
                            row.securityAt(),
                            row.failedAt(),
                            wire(row.legacy()),
                            wire(row.dueInbox()),
                            wire(row.dueAudit()),
                            wire(row.pinnedAudit()),
                            wire(row.dueSessions()),
                            wire(row.pinnedSessions()),
                            new BusinessStatus(
                                    2,
                                    business.completedAt(),
                                    wire(business.dueFields()),
                                    wire(business.protectedFields())));
                });
    }

    public File export(
            EntryActor actor,
            Instant from,
            Instant until,
            String action,
            String reason,
            boolean confirmed,
            String requestId) {
        try {
            if (!confirmed
                    || from == null
                    || until == null
                    || !until.isAfter(from)
                    || Duration.between(from, until).compareTo(Duration.ofDays(31)) > 0
                    || until.isAfter(now())
                    || (action != null && !action.matches("[A-Z][A-Z0-9_]{1,47}")))
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            String text = ServerText.text(reason, 512, true, false);
            return browser(
                    actor,
                    true,
                    () -> {
                        var rows = mapper.events(from, until, action, now());
                        if (rows.size() > 1000)
                            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
                        byte[] body = csv(rows);
                        Instant time = now();
                        UUID id = BusinessIds.at(time);
                        String hash;
                        try {
                            hash =
                                    HexFormat.of()
                                            .formatHex(
                                                    java.security.MessageDigest.getInstance(
                                                                    "SHA-256")
                                                            .digest(body));
                        } catch (java.security.NoSuchAlgorithmException impossible) {
                            throw new IllegalStateException(impossible);
                        }
                        Instant retain = time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                        require(
                                mapper.export(
                                        new RetentionMapper.Export(
                                                id,
                                                actor.issuer(),
                                                actor.subject(),
                                                from,
                                                until,
                                                action,
                                                text,
                                                rows.size(),
                                                hash,
                                                time,
                                                retain)));
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                id,
                                                actor.issuer(),
                                                actor.subject(),
                                                "AUDIT_EXPORT",
                                                id,
                                                "SUCCEEDED",
                                                "ORDINARY_METADATA",
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                retain)));
                        if (rows.stream().anyMatch(row -> !now().isBefore(row.retainUntil())))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        return new File(id, body);
                    });
        } catch (RuntimeException failure) {
            auditTx.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                "AUDIT_EXPORT_ATTEMPT",
                                                null,
                                                "DENIED",
                                                failure instanceof ApiException api
                                                        ? api.code().name()
                                                        : "STATE_UNAVAILABLE",
                                                null,
                                                null,
                                                UUID.randomUUID().toString(),
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
            if (failure instanceof ApiException
                    || failure instanceof SecurityStateException
                    || failure instanceof SsoStateUnavailableException) throw failure;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private <T> T browser(EntryActor actor, boolean recent, Supplier<T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    Supplier<T> guarded =
                                            () -> {
                                                if (!entry.shareGate())
                                                    throw new ApiException(
                                                            ApiErrorCode
                                                                    .AUTHORIZATION_STATE_UNAVAILABLE);
                                                var principal =
                                                        entry.findPrincipal(
                                                                actor.issuer(), actor.subject());
                                                var ready =
                                                        principal != null
                                                                        && entry.shareProfile(
                                                                                principal.id())
                                                                ? entry.profileWithReadiness(
                                                                        principal.id())
                                                                : null;
                                                PlatformAuthority.require(
                                                        recent
                                                                ? "platform.audit.export"
                                                                : "platform.administrator.manage",
                                                        principal,
                                                        ready == null ? null : ready.base(),
                                                        principal != null
                                                                && entry.activeAdministrator(
                                                                        principal.id()));
                                                org.las.log.authorization.PeopleAdmission
                                                        .requireCaller(ready.ready());
                                                return work.get();
                                            };
                                    if (!recent) return guarded.get();
                                    try {
                                        return passwords.withRecent(actor.login(), guarded);
                                    } catch (SecurityStateException required) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    static byte[] csv(List<RetentionMapper.Event> rows) {
        var result = new StringBuilder(HEADER);
        for (var row : rows) {
            Object[] cells = {
                row.eventId(),
                row.occurredAt(),
                row.actorKind(),
                row.actorIssuer(),
                row.actorSubject(),
                row.action(),
                row.targetId(),
                row.outcome()
            };
            for (int index = 0; index < cells.length; index++) {
                if (index > 0) result.append(',');
                String text = cells[index] == null ? "" : cells[index].toString();
                String leading = text.stripLeading();
                if (!leading.isEmpty() && "=+-@".indexOf(leading.charAt(0)) >= 0) text = "'" + text;
                result.append('"').append(text.replace("\"", "\"\"")).append('"');
            }
            result.append("\r\n");
            if (result.length() > 4 * 1024 * 1024)
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        byte[] bytes = result.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 4 * 1024 * 1024) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return bytes;
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static String wire(long count) {
        return Long.toString(count);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
