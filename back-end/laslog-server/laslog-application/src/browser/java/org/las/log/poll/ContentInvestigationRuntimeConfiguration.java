package org.las.log.poll;

import org.las.log.announcement.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.overview.ContentInvestigationController;
import org.las.log.platform.audit.ContentInvestigationAudit;
import org.las.log.platform.audit.InvestigationAccessMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.storage.ContentFileStore;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import({ContentInvestigationController.class, AnnouncementInvestigationFileController.class})
public class ContentInvestigationRuntimeConfiguration {
    @Bean
    ContentInvestigationAudit contentInvestigationAudit(
            InvestigationAccessMapper mapper,
            EntryMapper entry,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        return new ContentInvestigationAudit(mapper, entry, time, transactions);
    }

    @Bean
    PollInvestigationService pollInvestigation(
            ContentAccess access,
            PollMapper polls,
            PollInvestigationMapper evidence,
            PasswordEvidenceCustody passwords,
            ContentInvestigationAudit audit,
            TimeAuthority time,
            org.las.log.api.pagination.ProtectedCursor cursors) {
        return new PollInvestigationService(
                access, polls, evidence, passwords, audit, time, cursors);
    }

    @Bean
    AnnouncementInvestigationService announcementInvestigation(
            ContentAccess access,
            AnnouncementMapper announcements,
            AnnouncementFileMapper files,
            PasswordEvidenceCustody passwords,
            ContentInvestigationAudit audit,
            ContentFileStore store,
            TimeAuthority time) {
        return new AnnouncementInvestigationService(
                access, announcements, files, passwords, audit, store, time);
    }
}
