package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.sql.Connection;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.notification.ImmediateInbox;
import org.las.log.platform.notification.NoticeContext;
import org.las.log.project.ProjectTaskCommands.TaskSpec;
import org.las.log.project.ProjectTaskQueries.Priority;
import org.las.log.project.ProjectTaskQueries.State;
import org.las.log.project.ProjectTaskWrite.Request;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

@Import(ProjectTaskAlertsIntegrationTest.Measurement.class)
class ProjectTaskAlertsIntegrationTest extends ProjectProfileFixture {
    @Autowired ProjectAuthority authority;
    @Autowired ProjectTaskMapper taskMapper;
    @Autowired ProjectTaskAlertMapper alertMapper;
    @Autowired PreparedCount statements;
    ProjectTaskAlerts alerts;
    ProjectTaskQueries reads;
    ProjectTaskCommands writes;
    ProjectTaskDeadlineReminders reminders;

    @BeforeEach
    void alerts() {
        var browser =
                new ProjectTaskAccess(
                        entry, authority, facts, taskMapper, sessions, access, time, ISSUER);
        alerts = new ProjectTaskAlerts(browser, alertMapper);
        var references = references();
        reads = new ProjectTaskQueries(browser, taskMapper, cursor, references);
        writes =
                new ProjectTaskCommands(
                        taskMapper,
                        browser,
                        new ProjectTaskWrite(browser, taskMapper, members, entry),
                        documents(),
                        references);
        reminders = worker();
    }

    @AfterEach
    void disableThisTestProjects() {
        jdbc.sql(
                        "UPDATE laslog.projects SET business_status='PAUSED' WHERE project_id IN(SELECT project_id FROM laslog.project_owners WHERE principal_id=:owner)")
                .param("owner", id(owner))
                .update();
    }

    @Test
    void previewCountsOnlyCurrentAssignedOpenTasksAndStopsAtItsTimeBoundary() {
        UUID p = project(), paused = project(), archived = project(), suspended = project();
        for (UUID id : List.of(p, paused, archived, suspended)) join(id, other);
        UUID overdue = task(p, "Overdue", at.plusSeconds(1), other);
        UUID nearest = task(p, "Nearest", at.plusSeconds(20), other);
        UUID next = task(p, "Later", at.plusSeconds(72 * 3600L + 10), other);
        UUID undated = task(p, "No deadline", null, other);
        task(p, "Not assigned to caller", at.plusSeconds(8), owner);
        UUID complete = task(p, "Completed", at.plusSeconds(10), other);
        writes.complete(other, p, complete, taskGuard(other, p, complete), null);
        for (UUID hidden : List.of(paused, archived, suspended))
            task(hidden, "Hidden", at.plusSeconds(10), other);
        state(paused, "PAUSED");
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", archived)
                .update();
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", suspended)
                .update();
        wall.current = at.plusSeconds(2);
        var read = alerts.mine(other);
        assertThat(read.summary().total()).isEqualTo(4);
        assertThat(read.summary().dueSoon()).isEqualTo(1);
        assertThat(read.summary().overdue()).isEqualTo(1);
        assertThat(read.summary().items())
                .extracting(ProjectTaskAlerts.Item::taskId)
                .containsExactly(overdue, nearest, next, undated);
        assertThat(alerts.mine(admin).summary().total()).isZero();
        assertThat(read.validUntil()).isEqualTo(at.plusSeconds(10));
        wall.advanceAtNextCommit = at.plusSeconds(10);
        code(() -> alerts.mine(other), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(alerts.mine(other).summary().dueSoon()).isEqualTo(2);
        end(p, other);
        assertThat(alerts.mine(other).summary().total()).isZero();
    }

    @Test
    void previewOrdersFiveBucketsUsingShanghaiMidnightAndOnlyShowsCurrentPrerequisiteFact() {
        UUID p = project();
        join(p, other);
        join(p, admin);
        Instant midnight = Instant.parse("2026-11-05T16:00:00Z");
        UUID future = task(p, "Tomorrow", midnight.plusSeconds(1), other, admin);
        UUID today = task(p, "Today", midnight.minusSeconds(1), other);
        UUID overdue = task(p, "Overdue", at.plusSeconds(1), other);
        UUID ordinary1 = task(p, "First undated", null, other);
        UUID ordinary2 = task(p, "Second undated", null, other);
        UUID inProgress = task(p, "Undated work in progress", null, other);
        writes.state(other, p, inProgress, taskGuard(other, p, inProgress), State.IN_PROGRESS);
        UUID prereq = task(p, "Unassigned prerequisite", null);
        writes.dependency(owner, p, future, prereq, taskGuard(owner, p, future), true);

        wall.current = at.plusSeconds(2);
        var snapshot = alerts.mine(other).summary();
        var firstOrdinary =
                List.of(ordinary1, ordinary2).stream()
                        .min(Comparator.comparing(UUID::toString))
                        .orElseThrow();
        assertThat(snapshot.total()).isEqualTo(6);
        assertThat(snapshot.overdue()).isOne();
        assertThat(snapshot.items())
                .extracting(ProjectTaskAlerts.Item::taskId)
                .containsExactly(overdue, today, future, inProgress, firstOrdinary);
        assertThat(snapshot.items())
                .extracting(item -> item.bucket().name())
                .containsExactly("OVERDUE", "TODAY", "UPCOMING", "UNDATED_IN_PROGRESS", "OTHER");
        assertThat(snapshot.items().get(2))
                .satisfies(
                        item -> {
                            assertThat(item.projectName()).isEqualTo("Task alerts fixture");
                            assertThat(item.state()).isEqualTo(State.TODO);
                            assertThat(item.hasUnfinishedPrerequisite()).isTrue();
                        });
        assertThat(alerts.mine(admin).validUntil()).isEqualTo(midnight);
        writes.complete(owner, p, prereq, taskGuard(owner, p, prereq), null);
        assertThat(alerts.mine(other).summary().items().get(2).hasUnfinishedPrerequisite())
                .isFalse();
    }

    @Test
    void concurrentWorkersSendOnlyCurrentPhaseAndDeduplicateAssigneeAndCreator() throws Exception {
        UUID p = project();
        join(p, other);
        UUID task = task(p, "Deadline", at.plusSeconds(72 * 3600L), owner, other);
        UUID unassignedCreator =
                task(p, "Creator-only overdue recipient", at.plusSeconds(96 * 3600L), other);
        var ready = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> tick =
                    () -> {
                        ready.await(10, TimeUnit.SECONDS);
                        return worker().runBatch(100);
                    };
            var a = pool.submit(tick);
            var b = pool.submit(tick);
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(0, 2);
        }
        state(p, "PAUSED");
        wall.current = at.plusSeconds(48 * 3600L);
        assertThat(reminders.runBatch(100)).isZero();
        end(p, other);
        wall.current = at.plusSeconds(72 * 3600L);
        state(p, "IN_PROGRESS");
        assertThat(reminders.runBatch(100)).isOne();
        assertThat(reminders.runBatch(100)).isZero();
        var sent = sent(task);
        assertThat(sent)
                .hasSize(3)
                .allSatisfy(
                        row -> {
                            assertThat(row)
                                    .containsEntry("state", "DELIVERED")
                                    .containsEntry("actor_kind", "SYSTEM");
                            assertThat(row.get("notification_id")).isNotNull();
                        });
        assertThat(sent.stream().map(row -> row.get("kind")))
                .containsExactlyInAnyOrder(
                        "PROJECT_TASK_DUE_3D", "PROJECT_TASK_DUE_3D", "PROJECT_TASK_OVERDUE");
        assertThat(
                        sent.stream()
                                .filter(row -> row.get("kind").equals("PROJECT_TASK_OVERDUE"))
                                .findFirst()
                                .orElseThrow()
                                .get("principal_id"))
                .isEqualTo(id(owner));
        assertThat(sent(unassignedCreator)).isEmpty();
        wall.current = at.plusSeconds(96 * 3600L);
        assertThat(reminders.runBatch(100)).isOne();
        assertThat(sent(unassignedCreator))
                .singleElement()
                .satisfies(
                        row ->
                                assertThat(row)
                                        .containsEntry("principal_id", id(owner))
                                        .containsEntry("state", "DELIVERED")
                                        .containsEntry("kind", "PROJECT_TASK_OVERDUE"));
    }

    @Test
    void crossingDeadlineOrFailedDeliveryRollsBackAndSuppressedSourceCannotSend() {
        UUID p = project();
        join(p, other);
        UUID task = task(p, "Boundary", at.plusSeconds(1), other);
        wall.advanceAtNextCommit = at.plusSeconds(1);
        code(() -> reminders.runBatch(1), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(wall.commitAdvanced).isTrue();
        assertNoDelivery(task);
        jdbc.sql(
                        """
                CREATE FUNCTION laslog.fail_fixture_deadline_inbox() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.kind='PROJECT_TASK_OVERDUE' AND NEW.recipient_id IN
                            (SELECT principal_id FROM laslog.platform_administrators WHERE active) THEN
                        RETURN NULL;
                    END IF;
                    RETURN NEW;
                END $$
                """)
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fail_fixture_deadline_inbox BEFORE INSERT ON laslog.platform_notifications FOR EACH ROW EXECUTE FUNCTION laslog.fail_fixture_deadline_inbox()")
                .update();
        try {
            join(p, admin);
            // Suppress exactly one row of the batch; the other inbox row must also roll back.
            jdbc.sql(
                            "INSERT INTO laslog.project_task_assignments SELECT project_id,:task,membership_id FROM laslog.project_memberships WHERE project_id=:p AND principal_id=:u")
                    .param("task", task)
                    .param("p", p)
                    .param("u", id(admin))
                    .update();
            code(() -> reminders.runBatch(100), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            assertNoDelivery(task);

            // The ordinary assignment intent from the public producer was not rolled back or
            // blocked by a failed reminder batch for this same task.
            var inbox = inbox();
            inbox.deliverBatch(100);
            var contexts = noticeContexts(inbox);
            assertThat(inbox.list(other))
                    .anySatisfy(
                            row -> {
                                assertThat(row.kind()).isEqualTo("PROJECT_TASK_ASSIGNED");
                                assertThat(contexts.open(other, row.id()).destination())
                                        .isEqualTo(
                                                new NoticeContext.Destination(
                                                        NoticeContext.Target.PROJECT_TASK,
                                                        task,
                                                        p));
                            });
            end(p, admin);
        } finally {
            jdbc.sql("DROP TRIGGER fail_fixture_deadline_inbox ON laslog.platform_notifications")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fail_fixture_deadline_inbox()").update();
        }
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            assertThat(entry.exclusiveGate()).isTrue();
                            jdbc.sql(
                                            "UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id IN (:owner,:other)")
                                    .param("owner", id(owner))
                                    .param("other", id(other))
                                    .update();
                        });
        assertThat(reminders.runBatch(100)).isZero();
        assertNoDelivery(task);
    }

    @Test
    void reminderWriteCostDoesNotScaleWithNumberOfDeliveredNotices() {
        UUID p = project();
        jdbc.sql(
                        """
                WITH tasks AS (
                    INSERT INTO laslog.project_tasks(project_id,task_id,creator_id,title,priority,state,deadline,created_at,updated_at)
                    SELECT :p,uuidv7(),:owner,'Batch deadline',1,'TODO',:deadline,:at,:at
                    FROM generate_series(1,121)
                    RETURNING task_id
                )
                INSERT INTO laslog.project_task_assignments
                SELECT m.project_id,t.task_id,m.membership_id FROM tasks t
                CROSS JOIN laslog.project_memberships m WHERE m.project_id=:p AND m.principal_id=:owner AND m.ended_at IS NULL
                """)
                .param("p", p)
                .param("owner", id(owner))
                .param("deadline", at.plusSeconds(3600).atOffset(ZoneOffset.UTC))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        int one = measure(1), twenty = measure(20), hundred = measure(100);
        assertThat(one).isBetween(1, 10).isEqualTo(twenty).isEqualTo(hundred);
        System.out.printf(
                "Prepared MyBatis statements: 1=%d, 20=%d, 100=%d%n", one, twenty, hundred);
        assertThat(
                        jdbc.sql(
                                        """
                SELECT count(*) FROM laslog.project_task_deadline_notices d
                JOIN laslog.platform_notification_outbox o ON o.event_id=d.event_id AND o.recipient_id=d.principal_id
                JOIN laslog.platform_notifications n ON n.event_id=d.event_id AND n.recipient_id=d.principal_id
                WHERE d.project_id=:p AND o.state='DELIVERED' AND n.retention_anchor_at=n.created_at
                """)
                                .param("p", p)
                                .query(Long.class)
                                .single())
                .isEqualTo(121);
        assertThat(reminders.runBatch(1)).isZero();
    }

    private int measure(int batch) {
        int[] count = {0};
        statements.current.set(count);
        try {
            assertThat(reminders.runBatch(batch)).isEqualTo(batch);
            return count[0];
        } finally {
            statements.current.remove();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Measurement {
        @Bean
        PreparedCount reminderStatementCount() {
            return new PreparedCount();
        }
    }

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "prepare",
                    args = {Connection.class, Integer.class}))
    static class PreparedCount implements Interceptor {
        final ThreadLocal<int[]> current = new ThreadLocal<>();

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            var count = current.get();
            if (count != null) count[0]++;
            return invocation.proceed();
        }
    }

    private ProjectTaskDeadlineReminders worker() {
        return new ProjectTaskDeadlineReminders(
                alertMapper,
                entry,
                new ImmediateInbox(notificationMapper),
                time,
                ISSUER,
                transactions);
    }

    private void assertNoDelivery(UUID task) {
        assertThat(sent(task)).isEmpty();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE target_id=:task AND reason='PROJECT_TASK_DEADLINE'")
                                .param("task", task)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    private List<java.util.Map<String, Object>> sent(UUID task) {
        return jdbc.sql(
                        """
                SELECT r.principal_id,o.kind,o.state,n.notification_id,a.actor_kind
                FROM laslog.project_task_deadline_notices r
                LEFT JOIN laslog.platform_notification_outbox o ON o.event_id=r.event_id AND o.recipient_id=r.principal_id
                LEFT JOIN laslog.platform_notifications n ON n.event_id=r.event_id AND n.recipient_id=r.principal_id
                LEFT JOIN laslog.platform_audit_events a ON a.event_id=r.event_id
                WHERE r.task_id=:task
                """)
                .param("task", task)
                .query()
                .listOfRows();
    }

    private UUID project() {
        return service.create(
                        owner,
                        "Task alerts fixture",
                        null,
                        "ENGINEERING",
                        "PREPARING",
                        true,
                        key(),
                        "fixture-alerts")
                .projectId();
    }

    private void join(UUID project, EntryActor actor) {
        assertThat(members.join(UUID.randomUUID(), project, id(actor), at)).isOne();
    }

    private void end(UUID project, EntryActor actor) {
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:time WHERE project_id=:p AND principal_id=:u")
                .param("time", time.instant().atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", id(actor))
                .update();
    }

    private void state(UUID project, String state) {
        jdbc.sql("UPDATE laslog.projects SET business_status=:s WHERE project_id=:p")
                .param("p", project)
                .param("s", state)
                .update();
    }

    private UUID task(UUID project, String title, Instant deadline, EntryActor... assignees) {
        UUID task =
                writes.create(
                                owner,
                                project,
                                new Request(
                                        reads.progress(owner, project).etag(), key(), "fixture"),
                                new TaskSpec(
                                        title,
                                        "Not a preview",
                                        Priority.NORMAL,
                                        null,
                                        deadline,
                                        null))
                        .targetId();
        for (var assignee : assignees) {
            if (assignee.equals(owner))
                writes.claim(owner, project, task, taskGuard(owner, project, task));
            else
                writes.assign(
                        owner, project, task, taskGuard(owner, project, task), id(assignee), true);
        }
        return task;
    }

    private Request taskGuard(EntryActor actor, UUID project, UUID task) {
        return new Request(reads.detail(actor, project, task).etag(), key(), "fixture");
    }
}
