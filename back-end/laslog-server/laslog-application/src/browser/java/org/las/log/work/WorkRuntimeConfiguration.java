package org.las.log.work;

import jakarta.servlet.DispatcherType;
import java.util.List;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.ContentAccess;
import org.las.log.identity.access.*;
import org.las.log.identity.bff.BffProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.project.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceRuntimeConfiguration;
import org.las.log.storage.ContentDeletionMapper;
import org.las.log.storage.ContentFileMaintenance;
import org.las.log.storage.ContentFileMapper;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.storage.ContentStorageRecovery;
import org.las.log.storage.ImageHeaderInspector;
import org.las.log.storage.LocalContentFileStore;
import org.las.log.storage.RecoverableContentFileStore;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import({
    WorkController.class,
    WorkLikeController.class,
    ProjectMediaController.class,
    ProjectInviteeThumbnailController.class,
    WorkFileController.class,
    ProjectPostMediaController.class,
    WorkAttributionController.class,
    WorkFileRangeResponseAdvice.class,
    ReferenceRuntimeConfiguration.class
})
public class WorkRuntimeConfiguration {
    @Bean
    ContentAccess contentAccess(
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new ContentAccess(entry, facts, sessions, access, time, query.issuer());
    }

    @Bean
    WorkCommands workCommands(
            WorkOperationMapper operations,
            WorkAuditMapper audit,
            WorkMapper works,
            PlatformJournal entry,
            TimeAuthority time) {
        return new WorkCommands(operations, audit, works, entry, time);
    }

    @Bean
    ContentCommandAudit contentCommandAudit(
            PlatformJournal journal, TimeAuthority time, PlatformTransactionManager transactions) {
        return new ContentCommandAudit(journal, time, transactions);
    }

    @Bean
    WorkImageReferences workImageReferences(BffProperties bff) {
        return new WorkImageReferences(bff.publicOrigin());
    }

    @Bean
    ContentStorageCoordinator workStorageCoordinator(WorkProperties properties) {
        return new ContentStorageCoordinator(properties.storageSettings());
    }

    @Bean(destroyMethod = "close")
    RecoverableContentFileStore workFileStore(
            WorkProperties properties,
            ContentStorageCoordinator coordinator,
            TimeAuthority time,
            ContentFileMapper catalog) {
        return new LocalContentFileStore(
                properties.storageSettings(), coordinator, time, catalog::known);
    }

    @Bean
    ContentFileMaintenance contentFileMaintenance(
            ContentDeletionMapper files,
            ContentFileMapper catalog,
            ContentFileStore store,
            WorkProperties properties,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        return new ContentFileMaintenance(
                files, catalog, store, properties.storageSettings(), time, transactions);
    }

    @Bean
    ImageHeaderInspector workImageInspector(WorkProperties properties) {
        return new ImageHeaderInspector(properties.images().headerMaxBytes());
    }

    @Bean
    ProjectMediaDocuments projectMediaDocuments(
            ProjectMediaMapper mapper,
            ProjectMembershipMapper membership,
            PlatformMutation platform,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            ImageHeaderInspector inspector,
            ContentFileMaintenance files,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        return new ProjectMediaDocuments(
                mapper,
                new PrivateProjectMediaStorage(store, coordinator, inspector, files),
                membership,
                platform,
                time,
                transactions);
    }

    @Bean
    ProjectMediaService projectMedia(
            ProjectMediaMapper mapper,
            ProjectMapper projects,
            ProjectMembershipMapper membership,
            ProjectAuthority authority,
            PlatformMutation platform,
            AuthorizationSubjects subjects,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            SsoAccessProperties query,
            TimeAuthority time,
            ProjectMediaDocuments documents,
            ReferenceDocuments references) {
        return new ProjectMediaService(
                mapper,
                projects,
                membership,
                authority,
                platform,
                subjects,
                new BrowserLoginAuthority(platform, sessions, access, query.issuer()),
                time,
                documents,
                references);
    }

    @Bean
    ProjectMediaIntegrity projectMediaIntegrity(
            ProjectMediaMapper mapper,
            PlatformTransactionManager transactions,
            List<ProjectMediaDocuments.OwnerProbe> owners) {
        return new ProjectMediaIntegrity(mapper, transactions, owners);
    }

    @Bean
    WorkImages workImages(
            ContentAccess access,
            WorkAuthority authority,
            WorkFileMapper files,
            ContentFileStore store,
            ImageHeaderInspector inspector) {
        return new WorkImages(access, authority, files, store, inspector);
    }

    @Bean
    WorkCatalogue workCatalogue(
            ContentAccess access,
            WorkMapper mapper,
            ProtectedCursor cursors,
            TimeAuthority time,
            ContentLikes likes) {
        return new WorkCatalogue(access, mapper, cursors, time, likes);
    }

    @Bean
    WorkQueries workQueries(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkAttributionMapper attributions,
            ProtectedCursor cursors,
            ContentLikes likes,
            ReferenceDocuments references,
            TimeAuthority time) {
        return new WorkQueries(
                access, authority, works, attributions, cursors, likes, references, time);
    }

    @Bean
    WorkAuthoring workAuthoring(
            ContentAccess access,
            WorkAuthority authority,
            ProjectAuthority projects,
            WorkMapper works,
            WorkAttributionMapper attributions,
            WorkFileMapper files,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            WorkText text,
            WorkImageReferences refs,
            WorkImages images,
            ReferenceDocuments referenceDocuments,
            ReferenceMentions referenceMentions) {
        return new WorkAuthoring(
                access,
                authority,
                projects,
                works,
                attributions,
                files,
                commands,
                commandAudit,
                text,
                refs,
                images,
                referenceDocuments,
                referenceMentions);
    }

    @Bean
    WorkService workService(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            ProjectActivityEvents activity,
            ReferenceDocuments referenceDocuments,
            ReferenceMentions referenceMentions) {
        return new WorkService(
                access,
                authority,
                works,
                commands,
                commandAudit,
                activity,
                referenceDocuments,
                referenceMentions);
    }

    @Bean
    WorkInteractions workInteractions(
            ContentAccess access,
            WorkAuthority authority,
            WorkLikeAccessMapper creators,
            ContentLikes likes,
            WorkCommands commands,
            ProtectedCursor cursors) {
        return new WorkInteractions(access, authority, creators, likes, commands, cursors);
    }

    @Bean
    WorkFileService workFileService(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkFileMapper files,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            WorkProperties properties,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            WorkImages images,
            ImageHeaderInspector inspector,
            ProtectedCursor cursors,
            ContentFileMaintenance maintenance) {
        return new WorkFileService(
                access,
                authority,
                works,
                files,
                commands,
                commandAudit,
                properties,
                store,
                coordinator,
                images,
                inspector,
                cursors,
                maintenance);
    }

    @Bean
    WorkAttributionExpiry workAttributionExpiry(
            WorkAttributionMapper mapper,
            WorkAuditMapper audit,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new WorkAttributionExpiry(mapper, audit, time, query.issuer());
    }

    @Bean
    WorkAttributionQueries workAttributionQueries(
            ContentAccess access,
            WorkAuthority authority,
            WorkAttributionMapper mapper,
            WorkAttributionExpiry expiry,
            ProtectedCursor cursors,
            TimeAuthority time,
            BffProperties bff) {
        return new WorkAttributionQueries(
                access, authority, mapper, expiry, cursors, time, bff.issuer().toString());
    }

    @Bean
    WorkAttributionService workAttributions(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkAttributionMapper mapper,
            WorkAttributionExpiry expiry,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            AuthorizationSubjects facts,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            SsoAccessProperties query) {
        return new WorkAttributionService(
                access,
                authority,
                works,
                mapper,
                expiry,
                commands,
                commandAudit,
                facts,
                time,
                transactions,
                query.issuer());
    }

    @Bean
    WorkStorageRecovery workStorageRecovery(
            RecoverableContentFileStore store,
            WorkMapper works,
            WorkFileMapper workFiles,
            ContentFileMapper catalog,
            org.las.log.announcement.AnnouncementFileMapper announcementFiles,
            org.las.log.poll.PollFileMapper pollFiles,
            ProjectMediaMapper media,
            WorkImageReferences refs,
            WorkProperties properties,
            ProjectMediaIntegrity projectMedia,
            PlatformTransactionManager transactions) {
        return new WorkStorageRecovery(
                store,
                new ContentStorageRecovery(
                        store, catalog, properties.storageSettings(), transactions),
                () ->
                        workFiles.fileCatalogConsistent()
                                && announcementFiles.fileCatalogConsistent()
                                && pollFiles.fileCatalogConsistent()
                                && media.fileCatalogConsistent(),
                works,
                refs,
                projectMedia,
                transactions);
    }

    @Bean
    WorkAuditService workAudit(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkDeletionMapper deletions,
            WorkAuditMapper audit,
            ProtectedCursor cursors,
            TimeAuthority time) {
        return new WorkAuditService(access, authority, works, deletions, audit, cursors, time);
    }

    @Bean
    WorkMaintenanceScheduler workMaintenance(
            WorkAttributionService attributions,
            ContentFileMaintenance files,
            ContentStorageOperations operations,
            BffProperties bff,
            WorkProperties properties,
            org.las.log.announcement.AnnouncementMaintenance announcements,
            org.las.log.poll.PollMaintenance polls,
            ProjectMediaService media) {
        return new WorkMaintenanceScheduler(
                attributions,
                files,
                operations,
                bff.workerInterval(),
                properties,
                announcements::expire,
                polls::reconcileOverdue,
                media);
    }

    // REQUEST-only content filters are synchronous, but must not disable async for unrelated
    // routes.
    @Bean
    FilterRegistrationBean<WorkFileReadScopeFilter> workFileReadScopeFilter(
            WorkProperties properties, ContentStorageCoordinator coordinator, TimeAuthority time) {
        var bean =
                new FilterRegistrationBean<>(
                        new WorkFileReadScopeFilter(properties, coordinator, time));
        bean.setName("work-file-read-scope");
        bean.setDispatcherTypes(DispatcherType.REQUEST);
        bean.setAsyncSupported(true);
        bean.setOrder(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 20);
        return bean;
    }

    @Bean
    FilterRegistrationBean<WorkJsonLimitFilter> workJsonLimitFilter(
            WorkProperties properties, ApiErrorWriter errors) {
        var bean = new FilterRegistrationBean<>(new WorkJsonLimitFilter(properties, errors));
        bean.setName("work-json-limit");
        bean.setDispatcherTypes(DispatcherType.REQUEST);
        bean.setAsyncSupported(true);
        bean.setOrder(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 10);
        return bean;
    }
}
