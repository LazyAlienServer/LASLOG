package org.las.log.poll;

import org.las.log.authorization.ContentAccess;
import org.las.log.bulletin.BulletinText;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.visitor.VisitorAssignmentService;
import org.las.log.project.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceMentions;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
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
@Import({
    PollController.class,
    ContentInvestigationRuntimeConfiguration.class,
    PollFileController.class
})
public class PollRuntimeConfiguration {
    @Bean
    PollAuthority pollAuthority(
            PollMapper polls,
            ProjectAuthority projects,
            ProjectContentAccess content,
            ServerAuthority servers,
            ServerScopes serverRows,
            WhitelistSupport support,
            BanPolicy bans,
            TimeAuthority time,
            ObjectProvider<VisitorAssignmentService> visitors) {
        return new PollAuthority(
                polls,
                projects,
                content,
                servers,
                serverRows,
                support,
                bans,
                time,
                visitors::getIfAvailable);
    }

    @Bean
    PollResults pollResults(PollMapper polls) {
        return new PollResults(polls);
    }

    @Bean
    PollBallotQueries pollBallotQueries(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollResults results,
            org.las.log.api.pagination.ProtectedCursor cursors,
            TimeAuthority time) {
        return new PollBallotQueries(access, authority, polls, results, cursors, time);
    }

    @Bean
    PollOperations pollOperations(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PlatformJournal journal,
            org.las.log.authorization.AuthorizationSubjects facts,
            ProjectContentAccess projects,
            TimeAuthority time) {
        return new PollOperations(access, authority, polls, journal, facts, projects, time);
    }

    @Bean
    PollBallotCommands pollBallotCommands(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            TimeAuthority time,
            ContentCommandAudit audit,
            PollOperations operations) {
        return new PollBallotCommands(access, authority, polls, time, audit, operations);
    }

    @Bean
    PollService pollService(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PlatformJournal entry,
            TimeAuthority time,
            BulletinText text,
            ContentCommandAudit audit,
            PollOperations operations,
            org.las.log.api.pagination.ProtectedCursor cursors,
            ReferenceDocuments references,
            ReferenceMentions mentions,
            @Qualifier("pollReferenceOwner")
                    ReferenceMentions.PublicationAudience referenceReaders) {
        return new PollService(
                access,
                authority,
                polls,
                entry,
                time,
                text,
                audit,
                operations,
                cursors,
                references,
                mentions,
                referenceReaders);
    }

    @Bean
    PollMaintenance pollMaintenance(
            PollMapper polls,
            PlatformGate entry,
            TimeAuthority time,
            org.springframework.transaction.PlatformTransactionManager transactions,
            PlatformJournal journal) {
        return new PollMaintenance(polls, entry, time, transactions, journal);
    }

    @Bean
    PollFileService pollFiles(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollFileMapper files,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            org.las.log.bulletin.BulletinAttachmentType types,
            PollService representations,
            PollOperations operations,
            ContentCommandAudit failures) {
        return new PollFileService(
                access,
                authority,
                polls,
                files,
                store,
                coordinator,
                types,
                representations,
                operations,
                failures);
    }
}
