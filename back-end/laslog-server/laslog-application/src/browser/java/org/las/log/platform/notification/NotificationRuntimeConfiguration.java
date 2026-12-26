package org.las.log.platform.notification;

import java.util.Map;
import org.las.log.announcement.AnnouncementNoticeMapper;
import org.las.log.platform.PlatformNoticeMapper;
import org.las.log.poll.PollNoticeMapper;
import org.las.log.project.ProjectNoticeMapper;
import org.las.log.project.ProjectTaskDeadlineReminders;
import org.las.log.server.ServerNoticeMapper;
import org.las.log.work.WorkNoticeMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(NotificationController.class)
public class NotificationRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public NotificationRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    PlatformNotificationService platformNotificationService(
            org.las.log.platform.notification.infrastructure.NotificationMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.bff.BffProperties bff,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new PlatformNotificationService(
                mapper, entry, access, sessions, time, bff.issuer().toString(), transactions);
    }

    @Bean
    NoticeContexts noticeContexts(
            PlatformNotificationService service,
            ProjectNoticeMapper project,
            WorkNoticeMapper work,
            PlatformNoticeMapper entry,
            ServerNoticeMapper server,
            AnnouncementNoticeMapper announcement,
            PollNoticeMapper poll) {
        return new NoticeContexts(
                service,
                Map.of(
                        NoticeContexts.Family.PROJECT,
                        project,
                        NoticeContexts.Family.WORK,
                        work,
                        NoticeContexts.Family.ENTRY,
                        entry,
                        NoticeContexts.Family.SERVER,
                        server,
                        NoticeContexts.Family.ANNOUNCEMENT,
                        announcement,
                        NoticeContexts.Family.POLL,
                        poll),
                time);
    }

    @Bean
    ImmediateInbox immediateInbox(
            org.las.log.platform.notification.infrastructure.NotificationMapper mapper) {
        return new ImmediateInbox(mapper);
    }

    @Bean
    @Primary
    NotificationWorkScheduler notificationWorkScheduler(
            PlatformNotificationService service, org.las.log.identity.bff.BffProperties bff) {
        return new NotificationWorkScheduler(
                "notifications",
                service::deliverBatch,
                bff.workerInterval(),
                Math.min(100, bff.workerBatch()));
    }

    @Bean
    NotificationWorkScheduler projectTaskReminderScheduler(
            ProjectTaskDeadlineReminders reminders, org.las.log.identity.bff.BffProperties bff) {
        return new NotificationWorkScheduler(
                "project-task-reminders",
                reminders::runBatch,
                bff.workerInterval(),
                Math.min(100, bff.workerBatch()));
    }
}
