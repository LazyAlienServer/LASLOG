package org.las.log.work;

import static org.mockito.Mockito.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.las.log.announcement.AnnouncementMaintenance;
import org.las.log.poll.PollMaintenance;
import org.las.log.project.ProjectMediaService;

class WorkMaintenanceSchedulerTest {
    @Test
    void failedPollAndAttributionLanesDoNotPreventAnnouncementExpiration() {
        var polls = mock(PollMaintenance.class);
        var attributions = mock(WorkAttributionService.class);
        var announcements = mock(AnnouncementMaintenance.class);
        when(polls.reconcileOverdue(1)).thenThrow(new IllegalStateException("poll fixture"));
        when(attributions.expireDueBatch(1))
                .thenThrow(new IllegalStateException("attribution fixture"));
        var properties = mock(WorkProperties.class);
        when(properties.cleanup())
                .thenReturn(new WorkProperties.Cleanup(Duration.ofMinutes(15), 1, Duration.ofHours(24)));
        var scheduler =
                new WorkMaintenanceScheduler(
                        attributions,
                        mock(ContentFileMaintenance.class),
                        mock(ContentStorageOperations.class),
                        Duration.ofMinutes(1),
                        properties,
                        announcements,
                        polls,
                        mock(ProjectMediaService.class));

        scheduler.reconcileOverdue();

        verify(announcements).expire(1);
    }
}
