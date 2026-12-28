package org.las.log.server;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.InputText;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.retention.BusinessTextProjection;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.server.infrastructure.ServerQueueMapper;
import org.las.log.time.TimeAuthority;

/** Authorized read models. Detailed reads and commands still belong to their original owners. */
public final class ServerQueueService {
    public enum View {
        SUMMARY,
        APPLICATIONS,
        APPEALS,
        BANS,
        LEDGER,
        ADMINISTRATORS;

        boolean activeOnly() {
            return this == APPLICATIONS || this == LEDGER;
        }

        String state(String value) {
            if (value == null) {
                return switch (this) {
                    case APPLICATIONS, APPEALS -> "SUBMITTED";
                    case BANS -> "ACTIVE";
                    default -> null;
                };
            }
            Set<String> states =
                    switch (this) {
                        case SUMMARY -> Set.of("ACTIVE", "ARCHIVED");
                        case APPLICATIONS ->
                                Set.of("SUBMITTED", "APPROVED", "REJECTED", "WITHDRAWN", "CLOSED");
                        case APPEALS ->
                                Set.of("SUBMITTED", "ACCEPTED", "REJECTED", "WITHDRAWN", "MOOT");
                        case BANS ->
                                Set.of("ACTIVE", "HISTORY", "EXPIRED", "LIFTED", "APPEAL_ACCEPTED");
                        default -> Set.of();
                    };
            if (value.equals("ALL") && !states.isEmpty()) return null;
            if (!states.contains(value)) throw invalid();
            return value;
        }
    }

    public record Filter(
            UUID serverId,
            UUID principalId,
            String search,
            String state,
            String kind,
            Instant from,
            Instant to,
            PageParameters page) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    public record Summary(
            UUID serverId,
            String name,
            String state,
            String intake,
            long pendingApplications,
            long pendingAppeals,
            long administrators) {}

    public record Record(
            UUID id,
            UUID serverId,
            String serverName,
            UUID principalId,
            ServerPerson person,
            String state,
            String kind,
            Instant at,
            Instant expiresAt,
            UUID relatedId,
            boolean self) {}

    public record Ledger(
            UUID serverId,
            String serverName,
            UUID principalId,
            ServerPerson person,
            long sourceCount,
            Instant effectiveUntil) {}

    private record Context(
            Map<UUID, ServerMapper.ManagedServer> managed,
            Set<UUID> observed,
            UUID caller,
            ServerQueueMapper.Window window,
            ProtectedCursor.Context binding,
            ProtectedCursor.Page cursor,
            int limit) {}

    public record Pending(long applications, long appeals) {}

    /** Authorization evidence for the overview's final recheck, never a response DTO. */
    public static final class ManagementProof {
        private final EntryActor actor;
        private final AuthorizationSubjects.Facts caller;
        private final long platformRevision;
        private final List<ServerMapper.ManagedServer> managed;
        private final Instant pendingExpiry;

        private ManagementProof(
                EntryActor actor,
                AuthorizationSubjects.Facts caller,
                long platformRevision,
                List<ServerMapper.ManagedServer> managed,
                Instant pendingExpiry) {
            this.actor = actor;
            this.caller = caller;
            this.platformRevision = platformRevision;
            this.managed = managed;
            this.pendingExpiry = pendingExpiry;
        }
    }

    public record ManagementInspection(
            boolean platform,
            Integer serverCount,
            boolean activeServer,
            Pending pending,
            ManagementProof proof) {}

    private final ServerMapper servers;
    private final ServerQueueMapper queues;
    private final AuthorizationSubjects facts;
    private final WhitelistAccess browser;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;
    private final String issuer;

    public ServerQueueService(
            ServerMapper servers,
            ServerQueueMapper queues,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            String issuer,
            BusinessTextProjection text,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.servers = servers;
        this.queues = queues;
        this.facts = facts;
        this.browser = new WhitelistAccess(entry, facts, sessions, access, issuer, text);
        this.cursors = cursors;
        this.time = time;
        this.issuer = issuer;
    }

    public ManagementInspection inspectManagement(
            EntryActor actor, boolean totals, boolean pending, boolean actions) {
        return WhitelistAccess.safe(
                () ->
                        browser.qualified(
                                actor,
                                WhitelistAccess.Mode.READY_READ,
                                null,
                                current -> {
                                    var caller = current.caller();
                                    if (!caller.member())
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    var at = now();
                                    boolean platform = caller.administrator();
                                    var managed =
                                            !platform || totals || pending
                                                    ? servers.managed(caller.id(), platform, at)
                                                    : null;
                                    boolean activeServer = false;
                                    ServerQueueMapper.Pending counts = null;
                                    if (managed != null) {
                                        if (managed.size() > 100) throw unavailable();
                                        if (managed.isEmpty() && !platform)
                                            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                        if (!managed.isEmpty()) {
                                            var roots = managementRoots(managed);
                                            if (actions)
                                                activeServer =
                                                        roots.stream()
                                                                .anyMatch(
                                                                        row ->
                                                                                row.state()
                                                                                        .equals(
                                                                                                "ACTIVE"));
                                            for (var row : managed) recheckAt(row.assignmentEnd());
                                            if (pending) {
                                                counts =
                                                        queues.pending(
                                                                new ServerQueueMapper.PendingScope(
                                                                        roots.stream()
                                                                                .map(
                                                                                        ServerScopes
                                                                                                        .Scope
                                                                                                ::id)
                                                                                .toList(),
                                                                        issuer,
                                                                        at));
                                                recheckAt(counts.expiresAt());
                                            }
                                        }
                                    }
                                    return new ManagementInspection(
                                            platform,
                                            totals ? managed.size() : null,
                                            activeServer,
                                            pending
                                                    ? counts == null
                                                            ? new Pending(0, 0)
                                                            : new Pending(
                                                                    counts.applications(),
                                                                    counts.appeals())
                                                    : null,
                                            new ManagementProof(
                                                    actor,
                                                    caller,
                                                    facts.platformRevision(),
                                                    managed,
                                                    counts == null ? null : counts.expiresAt()));
                                }));
    }

    /** Repeat the gate and current scope reads in their own owner transaction. */
    public void verifyManagement(
            EntryActor actor, ManagementProof proof, Instant retentionDeadline) {
        WhitelistAccess.safe(
                () ->
                        browser.qualified(
                                actor,
                                WhitelistAccess.Mode.READY_READ,
                                null,
                                current -> {
                                    if (!actor.equals(proof.actor)
                                            || !current.caller().equals(proof.caller)
                                            || facts.platformRevision() != proof.platformRevision)
                                        throw conflict();
                                    recheckAt(proof.pendingExpiry);
                                    recheckAt(retentionDeadline);
                                    if (proof.managed != null) {
                                        if (!proof.managed.isEmpty())
                                            managementRoots(proof.managed);
                                        var managed =
                                                servers.managed(
                                                        proof.caller.id(),
                                                        proof.caller.administrator(),
                                                        now());
                                        if (!managed.equals(proof.managed)) throw conflict();
                                        for (var row : managed) recheckAt(row.assignmentEnd());
                                    }
                                    return null;
                                }));
    }

    private List<ServerScopes.Scope> managementRoots(List<ServerMapper.ManagedServer> managed) {
        var revisions = new HashMap<UUID, Long>();
        for (var row : managed) revisions.put(row.id(), row.revision());
        var locked = servers.shareScopes(List.copyOf(revisions.keySet()));
        if (locked.size() != revisions.size()) throw conflict();
        for (var row : locked)
            if (!Objects.equals(revisions.get(row.id()), row.revision())) throw conflict();
        return locked;
    }

    public Page<Summary> summary(EntryActor actor, Filter filter) {
        return read(
                actor,
                View.SUMMARY,
                filter,
                context -> {
                    var rows = queues.summary(context.window());
                    var page = visible(context, rows, ServerQueueMapper.Summary::serverId);
                    var items = new ArrayList<Summary>(page.size());
                    for (var row : page) {
                        recheckAt(row.recheckAt());
                        items.add(
                                new Summary(
                                        row.serverId(),
                                        row.name(),
                                        row.state(),
                                        row.intake(),
                                        row.applications(),
                                        row.appeals(),
                                        row.administrators()));
                    }
                    return new Page<>(
                            items,
                            rows.size() > context.limit()
                                    ? next(context, "", page.getLast().serverId())
                                    : null);
                });
    }

    public Page<Record> records(EntryActor actor, View view, Filter filter) {
        return read(
                actor,
                view,
                filter,
                context -> {
                    var rows = queues.records(view, context.window());
                    var page = visible(context, rows, ServerQueueMapper.Row::serverId);
                    var people = people(page, ServerQueueMapper.Row::principalId);
                    var items = new ArrayList<Record>(page.size());
                    for (var row : page) {
                        recheckAt(row.recheckAt());
                        items.add(
                                new Record(
                                        row.id(),
                                        row.serverId(),
                                        context.managed().get(row.serverId()).name(),
                                        row.principalId(),
                                        person(people, row.principalId()),
                                        row.state(),
                                        row.kind(),
                                        row.at(),
                                        row.expiresAt(),
                                        row.relatedId(),
                                        row.principalId().equals(context.caller())));
                    }
                    return new Page<>(
                            items,
                            rows.size() > context.limit()
                                    ? next(
                                            context,
                                            page.getLast().at().toString(),
                                            page.getLast().id())
                                    : null);
                });
    }

    public Page<Ledger> ledger(EntryActor actor, Filter filter) {
        return read(
                actor,
                View.LEDGER,
                filter,
                context -> {
                    var rows = queues.ledger(context.window());
                    var page = visible(context, rows, ServerQueueMapper.LedgerRow::serverId);
                    var people = people(page, ServerQueueMapper.LedgerRow::principalId);
                    var items = new ArrayList<Ledger>(page.size());
                    for (var row : page) {
                        if (row.sourceCount() > 100) throw unavailable();
                        recheckAt(row.recheckAt());
                        items.add(
                                new Ledger(
                                        row.serverId(),
                                        context.managed().get(row.serverId()).name(),
                                        row.principalId(),
                                        person(people, row.principalId()),
                                        row.sourceCount(),
                                        row.effectiveUntil()));
                    }
                    return new Page<>(
                            items,
                            rows.size() > context.limit()
                                    ? next(
                                            context,
                                            page.getLast().serverId().toString(),
                                            page.getLast().principalId())
                                    : null);
                });
    }

    private <T> Page<T> read(
            EntryActor actor, View view, Filter filter, Function<Context, Page<T>> operation) {
        String state = view.state(filter.state());
        String kind = filter.kind();
        if (kind != null
                && !(view == View.SUMMARY && Set.of("OPEN", "PAUSED").contains(kind))
                && !(view == View.APPLICATIONS && Set.of("INITIAL", "RENEWAL").contains(kind)))
            throw invalid();
        if (filter.from() != null && filter.to() != null && !filter.from().isBefore(filter.to()))
            throw invalid();
        String search =
                filter.search() == null ? null : InputText.text(filter.search(), 64, true, false);
        int limit = filter.page().limit();
        return WhitelistAccess.safe(
                () ->
                        browser.qualified(
                                actor,
                                WhitelistAccess.Mode.READY_READ,
                                null,
                                current -> {
                                    var caller = current.caller();
                                    boolean platform = caller.administrator();
                                    if (!caller.member()
                                            || view == View.ADMINISTRATORS && !platform)
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    Instant at = now();
                                    var managed = servers.managed(caller.id(), platform, at);
                                    if (managed.size() > 100) throw unavailable();
                                    if (managed.isEmpty() && !platform)
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    var candidates =
                                            new HashMap<UUID, ServerMapper.ManagedServer>();
                                    for (var row : managed) {
                                        if (filter.serverId() == null
                                                || filter.serverId().equals(row.id()))
                                            candidates.put(row.id(), row);
                                    }
                                    var ids = List.copyOf(candidates.keySet());
                                    var observed = new HashSet<UUID>();
                                    if (filter.serverId() != null) {
                                        if (candidates.isEmpty())
                                            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                        observed.add(filter.serverId());
                                    }
                                    String bindingFilters =
                                            filter.principalId()
                                                    + ":"
                                                    + state
                                                    + ":"
                                                    + kind
                                                    + ":"
                                                    + filter.from()
                                                    + ":"
                                                    + filter.to()
                                                    + ":"
                                                    + (search == null ? "" : search);
                                    var binding =
                                            new ProtectedCursor.Context(
                                                    "SERVER_MANAGEMENT_" + view.name(),
                                                    caller.id(),
                                                    actor.login().loginId(),
                                                    actor.login().processGeneration(),
                                                    platform + ":" + filter.serverId(),
                                                    bindingFilters,
                                                    view == View.LEDGER
                                                            ? "SERVER_PERSON_ASC"
                                                            : view == View.SUMMARY
                                                                    ? "SERVER_ASC"
                                                                    : "TIME_ID_DESC",
                                                    limit);
                                    var cursor =
                                            filter.page().cursor() == null
                                                    ? cursors.first(binding)
                                                    : cursors.read(binding, filter.page().cursor());
                                    UUID after = cursor.lastId();
                                    var window =
                                            new ServerQueueMapper.Window(
                                                    ids,
                                                    issuer,
                                                    at,
                                                    filter.principalId(),
                                                    search,
                                                    state,
                                                    kind,
                                                    filter.from(),
                                                    filter.to(),
                                                    view == View.LEDGER && after != null
                                                            ? UUID.fromString(cursor.lastTime())
                                                            : null,
                                                    view != View.LEDGER
                                                                    && view != View.SUMMARY
                                                                    && after != null
                                                            ? Instant.parse(cursor.lastTime())
                                                            : null,
                                                    after,
                                                    limit + 1);
                                    Page<T> result =
                                            ids.isEmpty()
                                                    ? new Page<>(List.of(), null)
                                                    : operation.apply(
                                                            new Context(
                                                                    candidates,
                                                                    observed,
                                                                    caller.id(),
                                                                    window,
                                                                    binding,
                                                                    cursor,
                                                                    limit));
                                    verifyScope(view, candidates, observed, caller.id(), platform);
                                    return result;
                                }));
    }

    private void verifyScope(
            View view,
            Map<UUID, ServerMapper.ManagedServer> candidates,
            Set<UUID> observed,
            UUID caller,
            boolean platform) {
        // Lock only roots that contributed an emitted row, a continuation, or the exact filter.
        if (!observed.isEmpty()) {
            var locked = servers.shareScopes(List.copyOf(observed));
            if (locked.size() != observed.size()) throw conflict();
            for (var row : locked) {
                var proof = candidates.get(row.id());
                if (proof.revision() != row.revision()) throw conflict();
                if (view.activeOnly() && !row.state().equals("ACTIVE"))
                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            }
        }
        if (platform)
            return; // Caller profile and platform authority remain protected by the browser gate.
        var finalManaged = servers.managed(caller, false, now());
        if (finalManaged.isEmpty() || finalManaged.size() > 100) throw conflict();
        int remaining = observed.size();
        for (var row : finalManaged) {
            if (!observed.contains(row.id())) continue;
            if (!row.equals(candidates.get(row.id()))) throw conflict();
            recheckAt(row.assignmentEnd());
            remaining--;
        }
        if (remaining != 0) throw conflict();
    }

    private <T> Map<UUID, ServerPerson> people(List<T> rows, Function<T, UUID> key) {
        if (rows.isEmpty()) return Map.of();
        var people = new HashMap<UUID, ServerPerson>();
        for (var row : servers.people(rows.stream().map(key).distinct().toList()))
            people.put(row.principalId(), row);
        return people;
    }

    private static ServerPerson person(Map<UUID, ServerPerson> people, UUID id) {
        var row = people.get(id);
        if (row == null || row.kind().equals("DELETED_USER") || row.kind().equals("UNENTERED"))
            throw conflict();
        return row;
    }

    private static <T> List<T> visible(Context context, List<T> rows, Function<T, UUID> scope) {
        for (var row : rows) context.observed().add(scope.apply(row));
        int limit = context.limit();
        return rows.size() > limit ? rows.subList(0, limit) : rows;
    }

    private String next(Context context, String at, UUID id) {
        return cursors.next(context.binding(), context.cursor(), at, id);
    }

    private void recheckAt(Instant deadline) {
        if (deadline != null) time.before(deadline);
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static ApiException conflict() {
        return new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
