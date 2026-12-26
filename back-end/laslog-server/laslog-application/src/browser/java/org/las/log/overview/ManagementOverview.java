package org.las.log.overview;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.governance.OperationsStatusRead;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.platform.retention.AuditTrailRead;
import org.las.log.project.ProjectQueryService;
import org.las.log.server.ServerQueueService;
import org.las.log.time.TimeAuthority;
import org.las.log.work.StorageAdministration;

/** Composes independent, current owner reads; never a cross-domain database snapshot. */
public final class ManagementOverview {
    public enum Section {
        TOTALS,
        PENDING,
        OPERATIONS,
        STORAGE,
        GOVERNANCE,
        ACTIONS
    }

    public enum Scope {
        PLATFORM,
        SERVER
    }

    public enum Status {
        DATA,
        EMPTY,
        RESTRICTED,
        UNAVAILABLE
    }

    public enum Action {
        MEMBERS,
        INVITATIONS,
        PROJECTS,
        SERVERS,
        APPLICATIONS,
        APPEALS,
        ENTITLEMENTS
    }

    public record View(Scope scope, Map<Section, Block<?>> sections) {}

    public record Block<T>(Status status, @JsonInclude(JsonInclude.Include.ALWAYS) T data) {}

    public record ScopedTotals(int managedServers) {}

    public record PlatformTotals(int managedServers, long members, long visitors, long projects) {}

    public record Evidence(
            OperationsStatusRead.State state,
            @JsonInclude(JsonInclude.Include.ALWAYS) Instant observedAt,
            String evidence) {}

    public record Operations(Evidence application, Evidence gateway, Evidence delivery) {}

    public record Storage(
            Instant observedAt, boolean aged, String files, String bytes, String usableBytes) {}

    public record Governance(List<AuditTrailRead.RecentEvent> items, boolean limited) {}

    private static final Set<OperationsStatusRead.Section> OPERATION_SECTIONS =
            Set.of(
                    OperationsStatusRead.Section.APPLICATION,
                    OperationsStatusRead.Section.GATEWAY,
                    OperationsStatusRead.Section.DELIVERY);

    private final ServerQueueService servers;
    private final PlatformProfileService people;
    private final ProjectQueryService projects;
    private final OperationsStatusRead operations;
    private final StorageAdministration storage;
    private final AuditTrailRead audit;
    private final TimeAuthority time;
    private final Duration storageFreshness;

    public ManagementOverview(
            ServerQueueService servers,
            PlatformProfileService people,
            ProjectQueryService projects,
            OperationsStatusRead operations,
            StorageAdministration storage,
            AuditTrailRead audit,
            TimeAuthority time,
            Duration storageInterval) {
        this.servers = servers;
        this.people = people;
        this.projects = projects;
        this.operations = operations;
        this.storage = storage;
        this.audit = audit;
        this.time = time;
        this.storageFreshness = storageInterval.multipliedBy(3);
    }

    public View read(EntryActor actor, Set<Section> selection) {
        var access =
                servers.inspectManagement(
                        actor,
                        selection.contains(Section.TOTALS),
                        selection.contains(Section.PENDING),
                        selection.contains(Section.ACTIONS));
        var sections = new EnumMap<Section, Block<?>>(Section.class);
        Instant retentionDeadline = null;
        for (var section : selection) {
            if (section == Section.GOVERNANCE && access.platform()) {
                var recent = audit.recent(actor);
                retentionDeadline = recent.retainUntil();
                sections.put(section, governance(recent));
                continue;
            }
            var block =
                    switch (section) {
                        case TOTALS ->
                                access.platform()
                                        ? data(totals(actor, access.serverCount()))
                                        : data(new ScopedTotals(access.serverCount()));
                        case PENDING -> data(access.pending());
                        case ACTIONS -> data(actions(access));
                        case OPERATIONS ->
                                access.platform()
                                        ? data(operations(actor))
                                        : new Block<>(Status.RESTRICTED, null);
                        case STORAGE ->
                                access.platform()
                                        ? storage(actor)
                                        : new Block<>(Status.RESTRICTED, null);
                        case GOVERNANCE -> new Block<>(Status.RESTRICTED, null);
                    };
            sections.put(section, block);
        }
        servers.verifyManagement(actor, access.proof(), retentionDeadline);
        return new View(access.platform() ? Scope.PLATFORM : Scope.SERVER, sections);
    }

    private PlatformTotals totals(EntryActor actor, int serverCount) {
        var population = people.governancePopulation(actor);
        return new PlatformTotals(
                serverCount,
                population.members(),
                population.visitors(),
                projects.governanceCount(actor));
    }

    private static List<Action> actions(ServerQueueService.ManagementInspection access) {
        if (access.platform())
            return List.of(
                    Action.INVITATIONS,
                    Action.MEMBERS,
                    Action.SERVERS,
                    Action.APPLICATIONS,
                    Action.APPEALS,
                    Action.ENTITLEMENTS,
                    Action.PROJECTS);
        return access.activeServer()
                ? List.of(Action.SERVERS, Action.APPLICATIONS, Action.APPEALS, Action.ENTITLEMENTS)
                : List.of(Action.SERVERS, Action.APPEALS);
    }

    private Operations operations(EntryActor actor) {
        var value = operations.read(actor, OPERATION_SECTIONS);
        return new Operations(
                evidence(value.application()),
                evidence(value.gateway().check()),
                evidence(value.delivery().check()));
    }

    private Block<Storage> storage(EntryActor actor) {
        var sample = storage.capacity(actor);
        if (sample == null) return new Block<>(Status.UNAVAILABLE, null);
        Instant now = time.instant();
        if (sample.observedAt().isAfter(now)) return new Block<>(Status.UNAVAILABLE, null);
        return data(
                new Storage(
                        micros(sample.observedAt()),
                        Duration.between(sample.observedAt(), now).compareTo(storageFreshness) >= 0,
                        sample.files(),
                        sample.bytes(),
                        sample.usableBytes()));
    }

    private static Block<Governance> governance(AuditTrailRead.Recent recent) {
        if (recent.items().isEmpty())
            return new Block<>(recent.limited() ? Status.UNAVAILABLE : Status.EMPTY, null);
        return data(new Governance(recent.items(), recent.limited()));
    }

    private static Evidence evidence(OperationsStatusRead.Evidence value) {
        return new Evidence(value.state(), micros(value.observedAt()), value.evidence());
    }

    private static Instant micros(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private static <T> Block<T> data(T value) {
        return new Block<>(Status.DATA, value);
    }
}
