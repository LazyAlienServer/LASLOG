package org.las.log.announcement;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.visitor.VisitorAssignmentService;
import org.las.log.project.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceMentions;
import org.las.log.server.*;
import org.las.log.server.ServerScopes;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import(AnnouncementController.class)
public class AnnouncementRuntimeConfiguration {
    @Bean
    AnnouncementText announcementText() {
        return new AnnouncementText();
    }

    @Bean
    AnnouncementFileType announcementFileType() {
        return new AnnouncementFileType();
    }

    @Bean
    AnnouncementMaintenance announcementMaintenance(
            AnnouncementMapper mapper,
            PlatformGate entry,
            TimeAuthority time,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new AnnouncementMaintenance(mapper, entry, time, transactions);
    }

    @Bean
    AnnouncementAuthority announcementAuthority(
            AnnouncementMapper mapper,
            ProjectAuthority projects,
            ProjectContentAccess content,
            ServerAuthority servers,
            ServerScopes serverRows,
            TimeAuthority time,
            ObjectProvider<VisitorAssignmentService> visitors) {
        return new AnnouncementAuthority(
                mapper, projects, content, servers, serverRows, time, visitors::getIfAvailable);
    }

    @Bean
    AnnouncementService announcementService(
            WorkAccess access,
            AnnouncementAuthority authority,
            AnnouncementMapper mapper,
            PlatformJournal entry,
            AnnouncementText text,
            ProtectedCursor cursors,
            AuthorizationSubjects facts,
            TimeAuthority time,
            AnnouncementFileMapper files,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            ProjectContentAccess projects,
            WorkCommands commandAudit,
            ReferenceDocuments references,
            ReferenceMentions mentions,
            @Qualifier("announcementReferenceOwner")
                    ReferenceMentions.PublicationAudience referenceReaders) {
        return new AnnouncementService(
                access,
                authority,
                mapper,
                entry,
                text,
                cursors,
                facts,
                time,
                files,
                passwords,
                projects,
                commandAudit,
                references,
                mentions,
                referenceReaders);
    }

    @Bean
    AnnouncementFileService announcementFiles(
            WorkAccess access,
            AnnouncementAuthority authority,
            AnnouncementMapper mapper,
            AnnouncementFileMapper files,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            AnnouncementFileType types,
            WorkText names,
            TimeAuthority time,
            AnnouncementService commands,
            WorkCommands commandAudit,
            org.las.log.identity.session.PasswordEvidenceCustody passwords) {
        return new AnnouncementFileService(
                access,
                authority,
                mapper,
                files,
                store,
                coordinator,
                types,
                names,
                time,
                commands,
                commandAudit,
                passwords);
    }
}
