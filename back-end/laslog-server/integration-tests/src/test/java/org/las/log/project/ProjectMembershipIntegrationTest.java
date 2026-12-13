package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SecurityStateProperties;

/** Uses the same real PG/current-login public seam as project reads. */
class ProjectMembershipIntegrationTest extends ProjectReadFixture {
    @org.springframework.beans.factory.annotation.Autowired ProjectMembershipMapper memberships;
    ProjectMembershipService commands;

    @BeforeEach
    void commands() {
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "project-read",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        now),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        commands =
                new ProjectMembershipService(
                        memberships,
                        mapper,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        "https://auth.example");
    }

    @Test
    void namedVisitorInvitationDoesNotConsumeBeforePromotionAndOriginalKeyRecoversUnknownOutcome() {
        UUID project = project("Named visitor invitation project", "PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", readerId)
                .update();
        var issued =
                commands.issue(
                        owner,
                        project,
                        readerId,
                        "0",
                        "0",
                        "\"v0\"",
                        true,
                        "named-invite-once",
                        "issue");
        var invitation = commands.inspect(reader, null, issued.targetId());
        assertThat(invitation.principalId()).isEqualTo(readerId);
        assertThat(invitation.expiresAt()).isEqualTo(invitation.issuedAt().plusSeconds(7 * 86400L));
        assertThatThrownBy(
                        () ->
                                commands.respond(
                                        reader,
                                        invitation.invitationId(),
                                        "ACCEPT",
                                        "0",
                                        true,
                                        "recipient-accept-once",
                                        "accept"))
                .isInstanceOf(ApiException.class);
        assertThat(commands.inspect(reader, null, invitation.invitationId()).state())
                .isEqualTo("PENDING");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:u")
                .param("u", readerId)
                .update();
        jdbc.sql("DELETE FROM laslog.profile_contacts WHERE principal_id=:u")
                .param("u", readerId)
                .update();
        assertThatThrownBy(
                        () ->
                                commands.respond(
                                        reader,
                                        invitation.invitationId(),
                                        "ACCEPT",
                                        "0",
                                        true,
                                        "recipient-accept-once",
                                        "accept"))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e ->
                                assertThat(e.code())
                                        .isEqualTo(ApiErrorCode.PROFILE_INITIALIZATION_REQUIRED));
        assertThat(commands.inspect(reader, null, invitation.invitationId()).state())
                .isEqualTo("PENDING");
        org.las.log.test.PeopleFixtures.ready(jdbc, readerId);
        var accepted =
                commands.respond(
                        reader,
                        invitation.invitationId(),
                        "ACCEPT",
                        "0",
                        true,
                        "recipient-accept-once",
                        "accept");
        assertThat(service.authority(reader, project).relationship()).isEqualTo("MEMBER");
        assertThat(service.authority(reader, project).memberManage()).isFalse();
        assertThat(commands.status(reader, null, "recipient-accept-once").operationId())
                .isEqualTo(accepted.operationId());
        assertThat(
                        commands.respond(
                                        reader,
                                        invitation.invitationId(),
                                        "ACCEPT",
                                        "0",
                                        true,
                                        "recipient-accept-once",
                                        "lost-response")
                                .repeated())
                .isTrue();
        assertThat(
                        commands.issue(
                                        owner,
                                        project,
                                        readerId,
                                        "0",
                                        "0",
                                        "\"v0\"",
                                        true,
                                        "named-invite-once",
                                        "lost-response")
                                .operationId())
                .isEqualTo(issued.operationId());
        jdbc.sql("DELETE FROM laslog.profile_contacts WHERE principal_id=:u")
                .param("u", readerId)
                .update();
        var impact = commands.exitImpact(reader, project);
        assertThat(impact.projectId()).isEqualTo(project);
        var leave =
                commands.leave(
                        reader,
                        project,
                        impact.managementVersion(),
                        impact.ownerSetVersion(),
                        "\"v" + impact.managementVersion() + "\"",
                        true,
                        "recipient-exit-once",
                        "exit");
        assertThat(commands.status(reader, leave.operationId(), null).action())
                .isEqualTo("MEMBERSHIP_LEFT");
    }

    @Test
    void managementInspectionDoesNotRevealWhetherInaccessibleInvitationExists() {
        UUID hidden = project("Hidden invitation project", "PROJECT_PRIVATE"),
                foreign = project("Foreign invitation project", "PROJECT_PRIVATE");
        var hiddenInvite =
                commands.issue(
                        owner,
                        hidden,
                        readerId,
                        "0",
                        "0",
                        "\"v0\"",
                        true,
                        "inspect-hidden-invite",
                        "issue-hidden");
        var foreignInvite =
                commands.issue(
                        owner,
                        foreign,
                        readerId,
                        "0",
                        "0",
                        "\"v0\"",
                        true,
                        "inspect-foreign-invite",
                        "issue-foreign");
        assertThat(commands.inspect(reader, null, hiddenInvite.targetId()).invitationId())
                .isEqualTo(hiddenInvite.targetId());
        // Being the named recipient gives no project-management inspection authority.
        for (UUID invitation :
                List.of(hiddenInvite.targetId(), UUID.randomUUID(), foreignInvite.targetId())) {
            assertThatThrownBy(() -> commands.inspect(reader, hidden, invitation))
                    .isInstanceOf(ApiException.class)
                    .satisfies(
                            failure ->
                                    assertThat(((ApiException) failure).code())
                                            .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        }
        // Recipient-only inspection retains its deliberately invitation-specific concealment code.
        for (UUID invitation :
                List.of(hiddenInvite.targetId(), foreignInvite.targetId(), UUID.randomUUID())) {
            assertThatThrownBy(() -> commands.inspect(owner, null, invitation))
                    .isInstanceOf(ApiException.class)
                    .satisfies(
                            failure ->
                                    assertThat(((ApiException) failure).code())
                                            .isEqualTo(ApiErrorCode.INVITATION_UNAVAILABLE));
        }
    }
}
