package org.las.log.platform.governance;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.*;
import java.util.Set;
import javax.sql.DataSource;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.gateway.activity.GatewayReportingCoverage;
import org.las.log.gateway.execution.GatewayExecutionService;
import org.las.log.identity.access.SsoReconciliationService;
import org.las.log.identity.bff.BffProperties;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.availability.*;
import org.springframework.core.env.Environment;

/** Current local evidence only: no external probes, subject queues or infrastructure secrets. */
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class OperationsStatusRead {
    public enum Section {
        APPLICATION,
        DATABASE,
        STORAGE,
        TRANSFER,
        GATEWAY,
        EXECUTION,
        DELIVERY,
        RECONCILIATION
    }

    public enum State {
        CURRENT,
        DEGRADED,
        UNKNOWN,
        DISABLED
    }

    public record Evidence(State state, Instant observedAt, String evidence) {}

    public record Process(Instant startedAt, String uptimeMillis, String buildVersion) {}

    public record Pool(int active, int idle, int waiting, int limit) {}

    public record Volume(
            Instant observedAt, String files, String bytes, String freeBytes, String totalBytes) {}

    public record Execution(Evidence check, Integer pending, Boolean lowerBound) {}

    public record Transfer(
            Evidence check,
            int uploads,
            int uploadLimit,
            int downloads,
            int downloadLimit,
            int ordinary,
            int ordinaryLimit,
            int derivatives,
            String uploadRejected,
            String downloadRejected) {}

    public record Reporters(Evidence check, String expected, String fresh) {}

    public record Delivery(Evidence check, Integer delivered, Integer failed) {}

    /** Unselected sections are null. Selected checks distinguish unknown from disabled. */
    public record Snapshot(
            Instant asOf,
            Evidence application,
            Evidence database,
            Evidence storage,
            Transfer transfer,
            Reporters gateway,
            Delivery delivery,
            Evidence reconciliation,
            Process process,
            Pool databasePool,
            Volume storageVolume,
            Execution execution) {}

    private static final Set<Section> ALL = Set.of(Section.values());

    private final ContentAccess access;
    private final ApplicationAvailability application;
    private final ContentStorageOperations storage;
    private final GatewayReportingCoverage gateway;
    private final PlatformNotificationService notifications;
    private final SsoReconciliationService reconciliation;
    private final GatewayExecutionService execution;
    private final DataSource dataSource;
    private final String buildVersion;
    private final TimeAuthority time;
    private final Duration deliveryFreshness;
    private final boolean gatewayEnabled;
    private final boolean executionEnabled;
    private final boolean reconciliationEnabled;

    public OperationsStatusRead(
            ContentAccess access,
            ApplicationAvailability application,
            ContentStorageOperations storage,
            GatewayReportingCoverage gateway,
            PlatformNotificationService notifications,
            ObjectProvider<SsoReconciliationService> reconciliation,
            ObjectProvider<GatewayExecutionService> execution,
            DataSource dataSource,
            TimeAuthority time,
            BffProperties bff,
            Environment settings) {
        this.access = access;
        this.application = application;
        this.storage = storage;
        this.gateway = gateway;
        this.notifications = notifications;
        this.reconciliation = reconciliation.getIfAvailable();
        this.execution = execution.getIfAvailable();
        this.dataSource = dataSource;
        buildVersion = packagedBuildVersion();
        this.time = time;
        deliveryFreshness = bff.workerInterval().multipliedBy(3);
        gatewayEnabled = settings.getProperty("laslog.gateway.enabled", Boolean.class, false);
        executionEnabled =
                gatewayEnabled
                        && settings.getProperty(
                                "laslog.gateway.execution.enabled", Boolean.class, false);
        reconciliationEnabled =
                settings.getProperty("laslog.sso.reconciliation.enabled", Boolean.class, false);
    }

    public Snapshot read(EntryActor actor) {
        return read(actor, ALL);
    }

    /** Rechecks current authority; unrequested owners are not consulted. */
    public Snapshot read(EntryActor actor, Set<Section> sections) {
        return access.withCaller(
                actor,
                true,
                c -> {
                    if (!ContentAccess.platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return current(sections);
                });
    }

    private Snapshot current(Set<Section> sections) {
        Instant now = time.instant();
        boolean readApp = sections.contains(Section.APPLICATION);
        boolean readDatabase = sections.contains(Section.DATABASE);
        boolean readStorage = sections.contains(Section.STORAGE);
        boolean readTransfer = sections.contains(Section.TRANSFER);
        var volume = readStorage || readTransfer ? storage.snapshot() : null;
        return new Snapshot(
                now,
                readApp ? application(now) : null,
                readDatabase ? new Evidence(State.CURRENT, now, "QUALIFIED_DATABASE_READ") : null,
                readStorage
                        ? new Evidence(
                                volume.ready() ? State.CURRENT : State.DEGRADED,
                                now,
                                volume.ready() ? "PRIVATE_STORE_READY" : "PRIVATE_STORE_NOT_READY")
                        : null,
                readTransfer ? transfer(volume, now) : null,
                sections.contains(Section.GATEWAY) ? reporters(now) : null,
                sections.contains(Section.DELIVERY) ? delivery(now) : null,
                sections.contains(Section.RECONCILIATION) ? reconciliation(now) : null,
                readApp ? process() : null,
                readDatabase ? pool() : null,
                readStorage && volume.ready() ? volume(volume.usage()) : null,
                sections.contains(Section.EXECUTION) ? execution(now) : null);
    }

    private Evidence application(Instant now) {
        boolean accepting =
                application.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC
                        && application.getLivenessState() == LivenessState.CORRECT;
        return new Evidence(
                accepting ? State.CURRENT : State.DEGRADED,
                now,
                accepting ? "ACCEPTING_TRAFFIC" : "APPLICATION_NOT_READY");
    }

    // A dedicated resource deliberately does not populate Spring Boot's general info endpoint.
    private static String packagedBuildVersion() {
        try (var source =
                OperationsStatusRead.class.getResourceAsStream(
                        "/META-INF/laslog-operations-version.txt")) {
            if (source == null) return null;
            String version = new String(source.readNBytes(66), StandardCharsets.UTF_8).strip();
            return version.matches("[A-Za-z0-9][A-Za-z0-9._+-]{0,63}") ? version : null;
        } catch (IOException unavailable) {
            return null;
        }
    }

    private Process process() {
        var runtime = ManagementFactory.getRuntimeMXBean();
        return new Process(
                Instant.ofEpochMilli(runtime.getStartTime()),
                Long.toString(runtime.getUptime()),
                buildVersion);
    }

    private Pool pool() {
        try {
            if (!dataSource.isWrapperFor(HikariDataSource.class)) return null;
            var hikari = dataSource.unwrap(HikariDataSource.class);
            var observed = hikari.getHikariPoolMXBean();
            return observed == null
                    ? null
                    : new Pool(
                            observed.getActiveConnections(),
                            observed.getIdleConnections(),
                            observed.getThreadsAwaitingConnection(),
                            hikari.getMaximumPoolSize());
        } catch (SQLException unavailable) {
            return null;
        }
    }

    private static Volume volume(ContentStorageOperations.Usage sample) {
        if (sample == null) return null;
        var inventory = sample.inventory();
        return new Volume(
                sample.observedAt(),
                Long.toString(inventory.files()),
                Long.toString(inventory.bytes()),
                Long.toString(sample.usableBytes()),
                Long.toString(sample.volumeBytes()));
    }

    private Execution execution(Instant now) {
        if (!executionEnabled)
            return new Execution(
                    new Evidence(State.DISABLED, null, "GAME_EXECUTION_DISABLED"), null, null);
        if (execution == null)
            return new Execution(
                    new Evidence(State.UNKNOWN, null, "GAME_EXECUTION_UNAVAILABLE"), null, null);
        var observed = execution.pendingEvidence();
        return new Execution(
                new Evidence(State.CURRENT, now, "GAME_EXECUTION_PENDING"),
                observed.count(),
                observed.lowerBound());
    }

    private static Transfer transfer(ContentStorageOperations.Snapshot volume, Instant now) {
        var slots = volume.transfers();
        return new Transfer(
                new Evidence(
                        volume.ready() ? State.CURRENT : State.DEGRADED,
                        now,
                        "PROCESS_TRANSFER_SLOTS"),
                slots.upload().active(),
                slots.upload().limit(),
                slots.downloads(),
                slots.downloadLimit(),
                slots.ordinary().active(),
                slots.ordinary().limit(),
                slots.preview().active(),
                Long.toString(rejected(slots.upload())),
                Long.toString(rejected(slots.ordinary()) + rejected(slots.preview())));
    }

    private static long rejected(ContentStorageCoordinator.Transfer counter) {
        return counter.globalRejected() + counter.principalRejected();
    }

    private Reporters reporters(Instant now) {
        if (!gatewayEnabled)
            return new Reporters(
                    new Evidence(State.DISABLED, null, "GATEWAY_DISABLED"), null, null);
        var sample = gateway.current(now);
        if (sample == null)
            return new Reporters(
                    new Evidence(State.UNKNOWN, null, "REPORTING_NOT_CONFIGURED"), null, null);
        if (!sample.bounded())
            return new Reporters(
                    new Evidence(State.UNKNOWN, null, "REPORTER_SCOPE_LIMIT"), null, null);
        if (sample.expected() == 0)
            return new Reporters(
                    new Evidence(State.UNKNOWN, null, "NO_EXPECTED_REPORTERS"), "0", "0");
        boolean complete = sample.fresh() == sample.expected();
        return new Reporters(
                new Evidence(
                        complete ? State.CURRENT : State.DEGRADED,
                        sample.oldestFreshAt(),
                        complete ? "REPORTER_COVERAGE" : "REPORTER_COVERAGE_GAP"),
                Long.toString(sample.expected()),
                Long.toString(sample.fresh()));
    }

    private Delivery delivery(Instant now) {
        var run = notifications.deliveryRun();
        if (run == null)
            return new Delivery(new Evidence(State.UNKNOWN, null, "NO_DELIVERY_RUN"), null, null);
        boolean recent =
                !run.finishedAt().isAfter(now)
                        && now.isBefore(run.finishedAt().plus(deliveryFreshness));
        var check =
                recent && run.outcome().equals("OK")
                        ? new Evidence(State.CURRENT, run.finishedAt(), "DELIVERY_RUN_COMPLETED")
                        : new Evidence(
                                State.DEGRADED,
                                run.finishedAt(),
                                !recent
                                        ? "DELIVERY_EVIDENCE_STALE"
                                        : run.outcome().equals("RETRY_PENDING")
                                                ? "DELIVERY_RETRY_PENDING"
                                                : "DELIVERY_RUN_UNAVAILABLE");
        return run.outcome().equals("UNAVAILABLE")
                ? new Delivery(check, null, null)
                : new Delivery(check, run.delivered(), run.failed());
    }

    private Evidence reconciliation(Instant now) {
        if (!reconciliationEnabled)
            return new Evidence(State.DISABLED, null, "RECONCILIATION_DISABLED");
        var observed = reconciliation == null ? null : reconciliation.runtimeEvidence(now);
        if (observed == null)
            return new Evidence(State.UNKNOWN, null, "NO_RECONCILIATION_DISCOVERY");
        Instant at = observed.discoveredAt();
        if (observed.epochBlocked())
            return new Evidence(State.DEGRADED, now, "RECONCILIATION_EPOCH_BLOCKED");
        if (observed.rateLimited())
            return new Evidence(State.DEGRADED, now, "RECONCILIATION_RATE_LIMITED");
        if (at == null || at.isAfter(now))
            return new Evidence(State.UNKNOWN, null, "NO_RECONCILIATION_DISCOVERY");
        if (observed.capacityExceeded())
            return new Evidence(State.DEGRADED, at, "RECONCILIATION_CAPACITY_EXCEEDED");
        return now.isBefore(observed.freshUntil())
                ? new Evidence(State.CURRENT, at, "RECONCILIATION_DISCOVERY_CURRENT")
                : new Evidence(State.DEGRADED, at, "RECONCILIATION_EVIDENCE_STALE");
    }
}
