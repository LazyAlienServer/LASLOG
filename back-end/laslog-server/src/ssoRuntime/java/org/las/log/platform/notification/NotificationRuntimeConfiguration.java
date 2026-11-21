package org.las.log.platform.notification;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(NotificationController.class)
public class NotificationRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;
    public NotificationRuntimeConfiguration(org.las.log.time.TimeAuthority time) { this.time=time; }
    @Bean PlatformNotificationService platformNotificationService(org.las.log.platform.notification.infrastructure.NotificationMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,org.las.log.identity.bff.BffProperties bff,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new PlatformNotificationService(mapper,entry,access,sessions,time,bff.issuer().toString(),transactions);
    }
    @Bean NotificationWorkScheduler notificationWorkScheduler(PlatformNotificationService service,org.las.log.identity.bff.BffProperties bff) {
        return new NotificationWorkScheduler(service,bff.workerInterval(),Math.min(100,bff.workerBatch()));
    }
}
