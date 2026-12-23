package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.notification.NotificationPublisher;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class BanLifecycle {
    private final BanMapper mapper;
    private final ServerMapper servers;
    private final NotificationPublisher publisher;
    private final AuthorizationSubjects facts;
    private final GovernanceMapper governance;
    private final Clock clock;
    private final TransactionTemplate tx;

    public BanLifecycle(
            BanMapper mapper,
            ServerMapper servers,
            NotificationPublisher publisher,
            AuthorizationSubjects facts,
            GovernanceMapper governance,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.servers = servers;
        this.publisher = publisher;
        this.facts = facts;
        this.governance = governance;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void record(
            UUID principal,
            UUID server,
            UUID target,
            String action,
            String code,
            EntryActor actor) {
        Instant time = now();
        var profile = facts.target(principal);
        if (profile == null) unavailable();
        UUID event = BusinessIds.at(time);
        require(mapper.advanceGate());
        require(servers.advance(server, time));
        require(
                mapper.audit(
                        event,
                        actor == null ? profile.issuer() : actor.issuer(),
                        actor == null ? null : actor.subject(),
                        action,
                        target,
                        code,
                        time,
                        time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant()));
        var recipients = new TreeSet<UUID>();
        recipients.add(principal);
        for (var role : servers.assignments(server))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(
                    publisher.publish(
                            event,
                            recipient,
                            action.startsWith("BAN_APPEAL")
                                    ? "SERVER_BAN_APPEAL_CHANGED"
                                    : "SERVER_BAN_CHANGED",
                            time));
    }

    public boolean reconcile(BanMapper.Ban ban) {
        if (ban.state().equals("ACTIVE")
                && ban.expiresAt() != null
                && !now().isBefore(ban.expiresAt())) {
            end(ban, "EXPIRED", null, null, null);
            return true;
        }
        return false;
    }

    public void end(
            BanMapper.Ban ban, String state, UUID actorId, String reason, EntryActor actor) {
        if (ban.revision() == Long.MAX_VALUE) unavailable();
        require(mapper.endBan(ban.banId(), state, now(), actorId, reason));
        var pending = mapper.pending(ban.banId());
        if (pending != null) {
            require(mapper.endAppeal(pending.appealId(), "MOOT", now(), null, null));
            record(
                    pending.principalId(),
                    pending.serverId(),
                    pending.appealId(),
                    "BAN_APPEAL_MOOT",
                    "BAN_ENDED",
                    null);
        }
        record(ban.principalId(), ban.serverId(), ban.banId(), "SERVER_BAN_ENDED", state, actor);
    }

    public int expireBatch(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid ban expiry batch");
        return tx.execute(
                status -> {
                    governance.lockGate();
                    int count = 0;
                    for (var due : mapper.due(now(), limit)) {
                        servers.lock(due.serverId());
                        if (reconcile(mapper.lockBan(due.banId()))) count++;
                    }
                    return count;
                });
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
