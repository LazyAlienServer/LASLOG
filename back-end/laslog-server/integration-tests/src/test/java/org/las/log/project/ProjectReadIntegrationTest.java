package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.*;

class ProjectReadIntegrationTest extends ProjectReadFixture {
    @Test
    void equallyAuthorizedProjectsWithSameCreationTimeRemainDistinctAcrossCursorPages() {
        UUID one = project("Same-time first project", "PROJECT_PRIVATE"),
                two = project("Same-time second project", "PROJECT_PRIVATE");
        var expected = new ArrayList<>(List.of(one, two));
        expected.sort(Comparator.comparing(UUID::toString).reversed());
        var together = service.list(owner, "MINE", 20, null);
        assertThat(together.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactlyElementsOf(expected);
        assertThat(together.nextCursor()).isNull();
        var first = service.list(owner, "MINE", 1, null);
        assertThat(first.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(expected.getFirst());
        assertThat(first.nextCursor()).isNotBlank();
        var second = service.list(owner, "MINE", 1, first.nextCursor());
        assertThat(second.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(expected.getLast());
        assertThat(second.nextCursor()).isNull();
        assertThat(first.items().getFirst().createdAt())
                .isEqualTo(second.items().getFirst().createdAt());
        assertThat(service.authority(owner, one).relationship()).isEqualTo("OWNER");
        assertThat(service.authority(owner, two).relationship()).isEqualTo("OWNER");
    }

    @Test
    void publicMemberReadDoesNotDisclosePrivateProjectOrManagementRoster() {
        UUID visible = project("Member-visible discovery project", "MEMBER_VISIBLE"),
                hidden = project("Private undisclosed project", "PROJECT_PRIVATE");
        assertThat(service.list(reader, "READABLE", 20, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .contains(visible)
                .doesNotContain(hidden);
        assertThat(service.authority(reader, visible).readable()).isTrue();
        assertThatThrownBy(() -> service.authority(reader, hidden))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThatThrownBy(() -> service.members(reader, visible, 20, null))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThat(service.members(owner, hidden, 20, null).items())
                .extracting(ProjectMember::principalId)
                .containsExactly(ownerId);
    }

    @Test
    void authorizedLiteralSearchIntersectsFiltersBeforeKeysetAndDoesNotExposeAHiddenPeek() {
        UUID named = project("Gallery 25%_标记", "MEMBER_VISIBLE"),
                summarized = project("River gallery", "MEMBER_VISIBLE"),
                archived = project("Gallery 25%_标记 archived", "MEMBER_VISIBLE"),
                hidden = project("Gallery 25%_标记 private", "PROJECT_PRIVATE"),
                unrelated = project("Gallery 250标记", "MEMBER_VISIBLE");
        jdbc.sql(
                        "UPDATE laslog.projects SET project_type='ENGINEERING',business_status='IN_PROGRESS' WHERE project_id IN(:named,:summary,:arc,:hidden,:unrelated)")
                .param("named", named)
                .param("summary", summarized)
                .param("arc", archived)
                .param("hidden", hidden)
                .param("unrelated", unrelated)
                .update();
        jdbc.sql("UPDATE laslog.projects SET summary='gallery 25%_标记' WHERE project_id=:id")
                .param("id", summarized)
                .update();
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:id")
                .param("id", archived)
                .update();

        String text = "GALLERY 25%_标记";
        var expected = new ArrayList<>(List.of(named, summarized));
        expected.sort(Comparator.comparing(UUID::toString).reversed());
        var first =
                service.list(
                        reader, "READABLE", "ENGINEERING", "IN_PROGRESS", "ACTIVE", text, 1, null);
        assertThat(first.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(expected.getFirst());
        assertThat(first.nextCursor()).isNotBlank();
        var second =
                service.list(
                        reader,
                        "READABLE",
                        "ENGINEERING",
                        "IN_PROGRESS",
                        "ACTIVE",
                        text,
                        1,
                        first.nextCursor());
        assertThat(second.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(expected.getLast());
        assertThat(second.nextCursor()).isNull();
        assertThat(
                        service.list(
                                        reader,
                                        "READABLE",
                                        "ENGINEERING",
                                        "IN_PROGRESS",
                                        "ARCHIVED",
                                        text,
                                        20,
                                        null)
                                .items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(archived);
        assertThat(
                        service.list(
                                        reader,
                                        "MINE",
                                        "ENGINEERING",
                                        "IN_PROGRESS",
                                        "ACTIVE",
                                        text,
                                        20,
                                        null)
                                .items())
                .isEmpty();
        assertThatThrownBy(
                        () ->
                                service.list(
                                        reader,
                                        "READABLE",
                                        "ENGINEERING",
                                        "IN_PROGRESS",
                                        "ARCHIVED",
                                        text,
                                        1,
                                        first.nextCursor()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                service.list(
                                        reader,
                                        "READABLE",
                                        "ENGINEERING",
                                        "IN_PROGRESS",
                                        "ACTIVE",
                                        "different",
                                        1,
                                        first.nextCursor()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                service.list(
                                        owner,
                                        "READABLE",
                                        "ENGINEERING",
                                        "IN_PROGRESS",
                                        "ACTIVE",
                                        text,
                                        1,
                                        first.nextCursor()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void visitorGrantAndAdmissionAreIndependentAndSuspensionOverridesBoth() {
        UUID id = project("Visitor admission project", "PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", readerId)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", readerId)
                .param("p", id)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(service.list(reader, "READABLE", 20, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(id);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:id")
                .param("id", id)
                .update();
        assertThat(service.authority(reader, id).relationship()).isEqualTo("READER");
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:id")
                .param("id", id)
                .update();
        assertThat(service.list(reader, "READABLE", 20, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(id);
        assertThatThrownBy(() -> service.authority(reader, id)).isInstanceOf(ApiException.class);
        assertThat(service.authority(owner, id).owner()).isTrue();
        assertThat(service.authority(owner, id).mutable()).isFalse();
    }

    @Test
    void promotionKeepsIndependentPrivateReadButNeverProjectMembershipOrManagement() {
        UUID id = project("Promoted independent reader project", "PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", readerId)
                .update();
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:id")
                .param("id", id)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", readerId)
                .param("p", id)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("until", now.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .update();
        assertThat(service.authority(reader, id).relationship()).isEqualTo("READER");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:id")
                .param("id", readerId)
                .update();
        assertThat(service.authority(reader, id).relationship()).isEqualTo("READER");
        assertThat(service.list(reader, "READABLE", 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .contains(id);
        assertThat(service.list(reader, "MINE", 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(id);
        assertThat(service.list(reader, "MANAGEABLE", 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(id);
        wall.current = now.plusSeconds(10);
        assertThatThrownBy(() -> service.authority(reader, id)).isInstanceOf(ApiException.class);
        assertThat(service.list(reader, "READABLE", 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(id);
    }

    @Test
    void administratorExpiryEndsManagementWithoutEndingIndependentMemberRead() {
        UUID id = project("Expiring administrator project", "PROJECT_PRIVATE");
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", id)
                .param("u", readerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.member.manage')")
                .param("p", id)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,:at,:until)")
                .param("a", UUID.randomUUID())
                .param("p", id)
                .param("u", readerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("until", now.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .update();
        assertThat(service.authority(reader, id).memberManage()).isTrue();
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", id)
                .update();
        assertThat(service.authority(reader, id).memberManage()).isTrue();
        assertThat(service.authority(reader, id).mutable()).isFalse();
        assertThat(service.members(reader, id, 100, null).items())
                .extracting(ProjectMember::principalId)
                .contains(readerId);
        wall.current = now.plusSeconds(10);
        assertThat(service.authority(reader, id).relationship()).isEqualTo("MEMBER");
        assertThatThrownBy(() -> service.members(reader, id, 100, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void expiringPeekCannotPublishNextCursorWhenGrantEndsAtActualCommit() {
        UUID first = project("Indefinite first-page project", "PROJECT_PRIVATE"),
                peek = project("Expiring next-page project", "PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", readerId)
                .update();
        jdbc.sql(
                        "UPDATE laslog.projects SET visitor_admission=true WHERE project_id IN(:first,:peek)")
                .param("first", first)
                .param("peek", peek)
                .update();
        jdbc.sql("UPDATE laslog.projects SET created_at=:at WHERE project_id=:id")
                .param("at", now.plusSeconds(1).atOffset(ZoneOffset.UTC))
                .param("id", first)
                .update();
        Instant expires = now.plusSeconds(10);
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", readerId)
                .param("p", first)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", readerId)
                .param("p", peek)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("until", expires.atOffset(ZoneOffset.UTC))
                .update();
        // Warm actual SSO evidence before arming: its publication transaction is not the read
        // commit.
        var before = service.list(reader, "READABLE", 1, null);
        assertThat(before.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(first);
        assertThat(before.nextCursor()).isNotBlank();
        wall.advanceAtNextCommit = expires;
        assertThatThrownBy(() -> service.list(reader, "READABLE", 1, null))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        failure ->
                                assertThat(((ApiException) failure).code())
                                        .isEqualTo(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
        assertThat(wall.commitAdvanced).isTrue();
        var after = service.list(reader, "READABLE", 1, null);
        assertThat(after.items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(first);
        assertThat(after.nextCursor()).isNull();
    }
}
