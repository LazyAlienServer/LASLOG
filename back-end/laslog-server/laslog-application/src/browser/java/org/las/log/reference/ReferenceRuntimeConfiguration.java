package org.las.log.reference;

import java.util.List;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.notification.MentionNoticePublisher;
import org.las.log.platform.profile.ProfileReferenceOwner;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.las.log.project.ProjectMapper;
import org.las.log.project.ProjectReferenceOwner;
import org.las.log.server.ServerParticipationPolicy;
import org.las.log.server.ServerReferenceOwner;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.las.log.work.ProjectReferenceEditorController;
import org.las.log.work.ReferenceBacklinkController;
import org.las.log.work.ReferenceBacklinkPages;
import org.las.log.work.WorkAuthority;
import org.las.log.work.WorkMapper;
import org.las.log.work.WorkReferenceOwner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import({ReferenceBacklinkController.class, ProjectReferenceEditorController.class})
public class ReferenceRuntimeConfiguration {
    @Bean
    BulletinReferenceOwner announcementReferenceOwner(
            BulletinReferenceMapper rows, TimeAuthority time) {
        return new BulletinReferenceOwner(ReferenceKey.Kind.ANNOUNCEMENT, rows, time);
    }

    @Bean
    BulletinReferenceOwner pollReferenceOwner(BulletinReferenceMapper rows, TimeAuthority time) {
        return new BulletinReferenceOwner(ReferenceKey.Kind.POLL, rows, time);
    }

    @Bean
    PlanningReferenceOwner taskReferenceOwner(PlanningReferenceMapper rows, TimeAuthority time) {
        return new PlanningReferenceOwner(ReferenceKey.Kind.TASK, rows, time);
    }

    @Bean
    PlanningReferenceOwner stageReferenceOwner(PlanningReferenceMapper rows, TimeAuthority time) {
        return new PlanningReferenceOwner(ReferenceKey.Kind.STAGE, rows, time);
    }

    @Bean
    PlanningReferenceOwner milestoneReferenceOwner(
            PlanningReferenceMapper rows, TimeAuthority time) {
        return new PlanningReferenceOwner(ReferenceKey.Kind.MILESTONE, rows, time);
    }

    @Bean
    WorkReferenceOwner workReferenceOwner(
            WorkAuthority authority, WorkMapper works, TimeAuthority time) {
        return new WorkReferenceOwner(authority, works, time);
    }

    @Bean
    ProfileReferenceOwner profileReferenceOwner(ProfileMapper profiles) {
        return new ProfileReferenceOwner(profiles);
    }

    @Bean
    ProjectReferenceOwner projectReferenceOwner(ProjectMapper projects, TimeAuthority time) {
        return new ProjectReferenceOwner(projects, time);
    }

    @Bean
    ServerReferenceOwner serverReferenceOwner(
            ServerParticipationPolicy policy, ServerMapper servers, TimeAuthority time) {
        return new ServerReferenceOwner(policy, servers, time);
    }

    @Bean
    ReferenceResolver referenceResolver(List<ReferenceResolver.Owner> owners) {
        return new ReferenceResolver(owners);
    }

    @Bean
    ReferenceBacklinks referenceBacklinks(
            ReferenceResolver resolver, List<ReferenceBacklinks.Owner> owners) {
        return new ReferenceBacklinks(resolver, owners);
    }

    @Bean
    ReferenceBacklinkPages referenceBacklinkPages(
            ContentAccess access, ReferenceBacklinks backlinks, ProtectedCursor cursors) {
        return new ReferenceBacklinkPages(access, backlinks, cursors);
    }

    @Bean
    ReferenceMentions referenceMentions(
            ReferenceMentionMapper history, ReferenceResolver resolver, PlatformJournal journal) {
        return new ReferenceMentions(history, resolver, new MentionNoticePublisher(journal));
    }

    @Bean
    ReferenceDocuments referenceDocuments(ReferenceMapper index, ReferenceResolver resolver) {
        return new ReferenceDocuments(index, resolver);
    }
}
