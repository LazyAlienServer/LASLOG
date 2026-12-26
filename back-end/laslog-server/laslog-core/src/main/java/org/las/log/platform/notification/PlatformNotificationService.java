package org.las.log.platform.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Local durable notification delivery. It exposes only safe fixed kinds, never audit reasons or
 * protected bodies.
 */
public final class PlatformNotificationService {
    public record Reminder(UUID serverId, Instant effectiveUntil, int stageDays) {}

    public record Inbox(List<Notice> items, boolean hasMore) {}

    public enum Topic {
        PROJECT,
        WORK,
        SERVER,
        COMMUNITY,
        SYSTEM
    }

    public enum ReadState {
        ALL,
        UNREAD,
        READ
    }

    public record Filters(
            int page, int limit, boolean unread, Category category, Topic topic, ReadState read) {}

    @FunctionalInterface
    interface InboxProjection<T> {
        T apply(NoticeContext.Viewer viewer, Inbox inbox, Instant now);
    }

    public enum Category {
        PLATFORM,
        SERVER,
        PROJECT,
        CONTENT
    }

    public record Notice(
            UUID id,
            UUID eventId,
            String kind,
            Instant createdAt,
            Instant readAt,
            Reminder reminder) {}

    public record Preference(
            boolean whitelistRemindersEnabled, String revision, Instant updatedAt) {}

    public record DeliveryStatus(String pending, String delivered, Instant oldestPendingAt) {}

    public record DeliveryRun(Instant finishedAt, String outcome, int delivered, int failed) {}

    public record Backlog(
            String source,
            String failureCode,
            String pending,
            String delayed,
            String attempts,
            Instant oldestAt,
            Instant lastFailureAt,
            Instant nextRetryAt) {}

    public record DeliveryDiagnostics(
            Instant observedAt, DeliveryRun lastRun, List<Backlog> groups) {}

    private final NotificationMapper mapper;
    private final EntryMapper entry;
    private final BrowserLoginAuthority browser;
    private final Clock clock;
    private final NotificationDelivery delivery;
    private final TransactionTemplate tx;

    public PlatformNotificationService(
            NotificationMapper mapper,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.entry = entry;
        this.browser = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.clock = clock;

        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        delivery = new NotificationDelivery(mapper, tx, clock);
    }

    public int deliverBatch(int limit) {
        return delivery.run(limit);
    }

    public List<Notice> list(EntryActor actor) {
        return inbox(actor, 1, 100, false, null).items();
    }

    public Inbox inbox(EntryActor actor, int page, int limit, boolean unread, Category category) {
        return projectInbox(
                actor,
                new Filters(page, limit, unread, category, null, null),
                (viewer, inbox, observed) -> inbox);
    }

    <T> T projectInbox(EntryActor actor, Filters filter, InboxProjection<T> project) {
        if (filter.page() < 1
                || filter.limit() < 1
                || filter.limit() > 100
                || filter.unread() && filter.read() == ReadState.READ)
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return protectedOp(
                actor,
                () -> {
                    var recipient = principal(actor).id();
                    var observed = now();
                    var rows =
                            mapper.inbox(
                                    recipient,
                                    observed,
                                    (filter.page() - 1L) * filter.limit(),
                                    filter.limit() + 1,
                                    filter.unread() || filter.read() == ReadState.UNREAD,
                                    filter.category() == null ? null : filter.category().name(),
                                    filter.read() == ReadState.READ,
                                    filter.topic() == null ? null : filter.topic().name());
                    var items =
                            new java.util.ArrayList<Notice>(Math.min(filter.limit(), rows.size()));
                    Instant completed = now();
                    boolean more = false;
                    for (var row : rows) {
                        if (row.retentionAnchorAt() != null
                                && !completed.isBefore(
                                        row.retentionAnchorAt().plusSeconds(90 * 86400L))) continue;
                        if (items.size() == filter.limit()) {
                            more = true;
                            break;
                        }
                        items.add(notice(row));
                    }
                    return project.apply(viewer(recipient), new Inbox(items, more), completed);
                });
    }

    <T> T projectNotice(EntryActor actor, UUID id, InboxProjection<T> project) {
        return protectedOp(
                actor,
                () -> {
                    var recipient = principal(actor).id();
                    Instant observed = now();
                    var row = mapper.inboxNotice(id, recipient, observed);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return project.apply(
                            viewer(recipient), new Inbox(List.of(notice(row)), false), observed);
                });
    }

    private NoticeContext.Viewer viewer(UUID recipient) {
        if (!entry.shareProfile(recipient) || entry.profileSuppressed(recipient))
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        var profile = entry.profileWithReadiness(recipient);
        if (profile == null || profile.suspended())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        return new NoticeContext.Viewer(
                recipient,
                profile.member(),
                profile.member() && entry.activeAdministrator(recipient),
                profile.ready());
    }

    private static Notice notice(NotificationMapper.InboxRow row) {
        var reminder =
                row.serverId() == null
                        ? null
                        : new Reminder(row.serverId(), row.effectiveUntil(), row.stageDays());
        return new Notice(
                row.id(),
                row.eventId(),
                safeKind(row.kind()),
                row.createdAt(),
                row.readAt(),
                reminder);
    }

    public long unreadCount(EntryActor actor) {
        return protectedOp(actor, () -> mapper.unreadCount(principal(actor).id(), now()));
    }

    public void readAll(EntryActor actor) {
        // One statement snapshot: an older event delivered later must remain unread.
        protectedOp(actor, () -> mapper.readAll(principal(actor).id(), now()));
    }

    public Preference preference(EntryActor actor) {
        return protectedOp(actor, () -> preference(principal(actor).id()));
    }

    public Preference updatePreference(
            EntryActor actor,
            boolean enabled,
            boolean confirmed,
            String expected,
            String requestId) {
        try {
            if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return protectedOp(
                    actor,
                    () -> {
                        var principal = principal(actor);
                        org.las.log.authorization.PlatformAuthority.require(
                                "notification.self.preferences.update",
                                principal,
                                entry.profile(principal.id()),
                                false);
                        if (entry.lockPrincipal(actor.issuer(), actor.subject()) == null)
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        var current = preference(principal.id());
                        long revision = Long.parseLong(current.revision());
                        new org.las.log.api.ResourceVersion(revision).requireIfMatch(expected);
                        if (current.whitelistRemindersEnabled() == enabled) return current;
                        if (revision == Long.MAX_VALUE)
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        require(mapper.savePreference(principal.id(), enabled, revision, now()));
                        auditPreference(
                                actor,
                                principal.id(),
                                requestId,
                                "SUCCEEDED",
                                "PREFERENCE_UPDATED");
                        return preference(principal.id());
                    });
        } catch (ApiException denied) {
            preferenceFailure(actor, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (org.las.log.identity.session.SecurityStateException ended) {
            preferenceFailure(actor, requestId, "DENIED", "SESSION_EXPIRED");
            throw ended;
        } catch (org.las.log.identity.access.SsoStateUnavailableException unavailable) {
            preferenceFailure(actor, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException unavailable) {
            preferenceFailure(actor, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private Preference preference(UUID principal) {
        var row = mapper.preference(principal);
        return row == null
                ? new Preference(true, "0", null)
                : new Preference(
                        row.whitelistRemindersEnabled(),
                        Long.toString(row.revision()),
                        row.updatedAt());
    }

    private void auditPreference(
            EntryActor actor, UUID principal, String requestId, String outcome, String reason) {
        Instant time = now();
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                BusinessIds.at(time),
                                actor.issuer(),
                                actor.subject(),
                                "NOTIFICATION_PREFERENCE_UPDATE",
                                principal,
                                outcome,
                                reason,
                                null,
                                null,
                                requestId,
                                time,
                                time.plusSeconds(90 * 86400L))));
    }

    private void preferenceFailure(
            EntryActor actor, String requestId, String outcome, String reason) {
        try {
            tx.execute(
                    status -> {
                        auditPreference(actor, null, requestId, outcome, reason);
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public void read(EntryActor actor, UUID id) {
        protectedOp(
                actor,
                () -> {
                    var recipient = principal(actor).id();
                    if (id == null
                            || mapper.read(id, recipient, now()) != 1
                            || !mapper.readable(id, recipient, now()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return null;
                });
    }

    public DeliveryStatus status(EntryActor actor) {
        return adminQuery(
                actor,
                () -> {
                    var status = mapper.statusAt(now());
                    return new DeliveryStatus(
                            Long.toString(status.pending()),
                            Long.toString(status.delivered()),
                            status.oldestPendingAt());
                });
    }

    /** Latest local worker run only; does not inspect or scan the outbox. */
    public DeliveryRun deliveryRun() {
        return delivery.lastRun();
    }

    public DeliveryDiagnostics diagnostics(EntryActor actor) {
        return adminQuery(
                actor,
                () -> {
                    var time = now();
                    var groups =
                            mapper.queue(time).stream()
                                    .map(
                                            g ->
                                                    new Backlog(
                                                            g.source(),
                                                            g.failureCode(),
                                                            Long.toString(g.pending()),
                                                            Long.toString(g.delayed()),
                                                            Long.toString(g.attempts()),
                                                            g.oldestAt(),
                                                            g.lastFailureAt(),
                                                            g.nextRetryAt()))
                                    .toList();
                    return new DeliveryDiagnostics(time, delivery.lastRun(), groups);
                });
    }

    private <T> T adminQuery(EntryActor actor, Supplier<T> query) {
        return withLogin(
                actor,
                true,
                () -> {
                    var principal = principal(actor);
                    if (!entry.activeAdministrator(principal.id()))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    if (!entry.shareProfile(principal.id()))
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    org.las.log.authorization.PeopleAdmission.requireCaller(
                            entry.profileWithReadiness(principal.id()).ready());
                    return query.get();
                });
    }

    private <T> T protectedOp(EntryActor actor, Supplier<T> work) {
        return withLogin(actor, false, work);
    }

    private <T> T withLogin(EntryActor actor, boolean governance, Supplier<T> work) {
        Supplier<T> operation =
                () -> {
                    if (!entry.shareGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    return work.get();
                };
        return governance
                ? browser.qualified(actor, operation)
                : browser.ordinary(actor, operation);
    }

    private EntryMapper.Principal principal(EntryActor actor) {
        var principal = entry.findPrincipal(actor.issuer(), actor.subject());
        if (principal == null || principal.terminal())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        var profile = entry.profile(principal.id());
        if (profile == null) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (profile.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        org.las.log.authorization.PlatformAuthority.require(
                "notification.self.read", principal, profile, false);
        return principal;
    }

    private static String safeKind(String kind) {
        if (!NotificationDelivery.validKind(kind))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return kind;
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
