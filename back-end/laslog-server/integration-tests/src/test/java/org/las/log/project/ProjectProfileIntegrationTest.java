package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.*;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.platform.entry.EntryActor;

class ProjectProfileIntegrationTest extends ProjectProfileFixture {
    @Test
    void realCreateEstablishesReadableProfileAndFirstOwnerWithoutAdministrator() {
        var created =
                service.create(
                        owner,
                        "  星海 <script>\"项目\"  ",
                        "  第一行\r\n第二行  ",
                        true,
                        key(),
                        "create-test");
        assertThat(created.action()).isEqualTo("PROJECT_CREATED");
        assertThat(created.targetId()).isEqualTo(created.projectId());
        assertThat(created.notificationStatus()).isEqualTo("INTENT_RECORDED");
        var profile = service.profile(owner, created.projectId());
        assertThat(profile.name()).isEqualTo("星海 <script>\"项目\"");
        assertThat(profile.summary()).isEqualTo("第一行\n第二行");
        assertThat(profile.revision()).isEqualTo("0");
        var governance = queries.governance(owner, created.projectId());
        assertThat(governance.lifecycle()).isEqualTo("ACTIVE");
        assertThat(governance.visibility()).isEqualTo("MEMBER_VISIBLE");
        assertThat(governance.visitorAdmission()).isFalse();
        assertThat(queries.authority(owner, created.projectId()).relationship()).isEqualTo("OWNER");
        assertThat(queries.members(owner, created.projectId(), 20, null).items())
                .extracting(ProjectMember::principalId)
                .containsExactly(id(owner));
        assertThat(membership.impact(owner, created.projectId(), id(owner)).administrator())
                .isFalse();
        assertThat(service.profile(other, created.projectId()).name()).isEqualTo(profile.name());
    }

    UUID create() {
        return service.create(owner, "真实项目", null, true, key(), "create").projectId();
    }

    ProjectProfileService.Guard guard(UUID project) {
        var value = queries.governance(owner, project);
        return new ProjectProfileService.Guard(
                Long.parseLong(value.managementVersion()),
                Long.parseLong(value.ownerSetVersion()),
                true);
    }

    static String match(ProjectProfileService.Guard guard) {
        return new ResourceVersion(guard.managementVersion()).etag();
    }

    @Test
    void unicodeLimitsCountCodepointsAndKeepPlaintextPunctuation() {
        String astral = "😀".repeat(64), summary = "🌠".repeat(500);
        var first = service.create(owner, astral, summary, true, key(), "unicode");
        assertThat(service.profile(owner, first.projectId()).name()).isEqualTo(astral);
        assertThat(service.profile(owner, first.projectId()).summary()).isEqualTo(summary);
        var second =
                service.create(
                        owner, "👩‍💻 <script>'\"中文", "\u2003\r\n\u2003", true, key(), "unicode");
        assertThat(service.profile(owner, second.projectId()).name())
                .isEqualTo("👩‍💻 <script>'\"中文");
        assertThat(service.profile(owner, second.projectId()).summary()).isNull();
        code(
                () -> service.create(owner, astral + "a", null, true, key(), "long"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () -> service.create(owner, "a", summary + "a", true, key(), "long"),
                ApiErrorCode.INVALID_REQUEST);
        for (String bad :
                Arrays.asList(
                        null,
                        "",
                        "\u2003",
                        "\u00a0\u202f\u2007",
                        "\nvalid",
                        "valid\r",
                        "\u2028valid",
                        "valid\u2029",
                        "x\u0000",
                        "x\t",
                        "\ud800",
                        "\udc00"))
            code(
                    () -> service.create(owner, bad, null, true, key(), "invalid-name"),
                    ApiErrorCode.INVALID_REQUEST);
        for (String bad : List.of("\ud800", "\udc00", "x\u0000", "x\t"))
            code(
                    () -> service.create(owner, "valid", bad, true, key(), "invalid-summary"),
                    ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void originalCreateReplaySurvivesRestrictionAndNeverRenewsOriginalWindow() {
        String key = key();
        var first = service.create(owner, "  项目  ", "line\r\nnext", true, key, "first");
        jdbc.sql(
                        "INSERT INTO laslog.project_creation_restrictions(principal_id,imposed,revision,reason,updated_at) VALUES(:u,true,1,'fixture',:at)")
                .param("u", id(owner))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        var repeated = service.create(owner, "项目", "line\nnext", true, key, "retry");
        assertThat(repeated.operationId()).isEqualTo(first.operationId());
        assertThat(repeated.repeated()).isTrue();
        code(
                () -> service.create(owner, "different", null, true, key, "conflict"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        code(
                () -> service.create(owner, "new", null, true, key(), "restricted"),
                ApiErrorCode.PROJECT_CREATION_SUSPENDED);
        assertThat(membership.status(owner, null, key).operationId())
                .isEqualTo(first.operationId());
        wall.current = at.plusSeconds(86400);
        code(
                () -> service.create(owner, "项目", "line\nnext", true, key, "expired"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void visitorCannotCreateAndCurrentActorRestrictionPrecedesOriginalReplay() {
        String key = key();
        service.create(owner, "项目", null, true, key, "first");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(other))
                .update();
        code(
                () -> service.create(other, "访客项目", null, true, key(), "visitor"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:u")
                .param("u", id(owner))
                .update();
        code(
                () -> service.create(owner, "项目", null, true, key, "suspended-replay"),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    @Test
    void profileUpdateUsesStableManagementVersionAndOriginalReceiptNotCurrentDetail() {
        UUID project = create();
        var original = guard(project);
        String key = key();
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "changed",
                                null,
                                original,
                                null,
                                key(),
                                "missing-match"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "changed",
                                null,
                                original,
                                "\"v99\"",
                                key(),
                                "stale-match"),
                ApiErrorCode.PRECONDITION_FAILED);
        var changed =
                service.update(
                        owner,
                        project,
                        " changed ",
                        "summary",
                        original,
                        match(original),
                        key,
                        "first");
        assertThat(changed.action()).isEqualTo("PROJECT_PROFILE_CHANGED");
        assertThat(changed.targetId()).isEqualTo(project);
        assertThat(service.profile(owner, project).revision()).isEqualTo("1");
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "overwrite",
                                null,
                                original,
                                match(original),
                                key(),
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ARCHIVED',management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThat(
                        service.update(
                                        owner,
                                        project,
                                        "changed",
                                        "summary",
                                        original,
                                        match(original),
                                        key,
                                        "repeat")
                                .operationId())
                .isEqualTo(changed.operationId());
        var archived = guard(project);
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "overwrite",
                                null,
                                archived,
                                match(archived),
                                key(),
                                "archived"),
                ApiErrorCode.PROJECT_READ_ONLY);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(owner))
                .update();
        assertThat(membership.status(owner, null, key).operationId())
                .isEqualTo(changed.operationId());
        assertThat(
                        service.update(
                                        owner,
                                        project,
                                        "changed",
                                        "summary",
                                        original,
                                        match(original),
                                        key,
                                        "lost-owner-repeat")
                                .repeated())
                .isTrue();
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "new",
                                null,
                                archived,
                                match(archived),
                                key(),
                                "lost-owner"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void currentVisitorGrantAdmissionAndSuspensionGateProfileRead() {
        UUID project = create();
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(other))
                .update();
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", id(other))
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .update();
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThat(service.profile(other, project).name()).isEqualTo("真实项目");
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(service.profile(owner, project).name()).isEqualTo("真实项目");
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=false WHERE project_id=:p")
                .param("p", project)
                .update();
        wall.current = at.plusSeconds(10);
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.profile(other, UUID.randomUUID()), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    void delegate(UUID project, Instant until) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities(project_id,capability) VALUES(:p,'project.profile.update')")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,:at,:until)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", until == null ? null : until.atOffset(ZoneOffset.UTC))
                .update();
    }

    @Test
    void profileDelegationRequiresEffectiveConfiguredAdministratorInExactScope() {
        UUID project = create(), another = create();
        var g = guard(project);
        code(
                () ->
                        service.update(
                                other, project, "forbidden", null, g, match(g), key(), "ordinary"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        delegate(project, at.plusSeconds(10));
        assertThat(queries.authority(other, project).profileUpdate()).isTrue();
        var changed =
                service.update(other, project, "delegated", null, g, match(g), key(), "delegated");
        assertThat(service.profile(owner, project).name()).isEqualTo("delegated");
        var foreign = guard(another);
        code(
                () ->
                        service.update(
                                other,
                                another,
                                "cross-scope",
                                null,
                                foreign,
                                match(foreign),
                                key(),
                                "cross-scope"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(membership.status(other, changed.operationId(), null).action())
                .isEqualTo("PROJECT_PROFILE_CHANGED");
        wall.current = at.plusSeconds(10);
        var current = guard(project);
        assertThat(queries.authority(other, project).profileUpdate()).isFalse();
        code(
                () ->
                        service.update(
                                other,
                                project,
                                "expired",
                                null,
                                current,
                                match(current),
                                key(),
                                "expired"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void removingProfileCapabilityOrMembershipImmediatelyRevokesNormalWrite() {
        UUID project = create();
        delegate(project, null);
        var g = guard(project);
        jdbc.sql("DELETE FROM laslog.project_administrator_capabilities WHERE project_id=:p")
                .param("p", project)
                .update();
        code(
                () ->
                        service.update(
                                other,
                                project,
                                "no-config",
                                null,
                                g,
                                match(g),
                                key(),
                                "removed-config"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.profile.update')")
                .param("p", project)
                .update();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", id(other))
                .update();
        code(
                () ->
                        service.update(
                                other,
                                project,
                                "no-member",
                                null,
                                g,
                                match(g),
                                key(),
                                "lost-membership"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void platformReviewCannotImpersonateOwnerButExplicitReasonedInterventionWorks() {
        UUID project = create();
        var g = guard(project);
        assertThat(service.profile(admin, project).name()).isEqualTo("真实项目");
        code(
                () ->
                        service.update(
                                admin,
                                project,
                                "impersonated",
                                null,
                                g,
                                match(g),
                                key(),
                                "ordinary-platform"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.intervene(
                                admin, project, "changed", null, "OTHER", "review", g, match(g),
                                key(), "context"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.intervene(
                                admin,
                                project,
                                "changed",
                                null,
                                "OWNER_REQUEST",
                                " ",
                                g,
                                match(g),
                                key(),
                                "reason"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.intervene(
                                owner,
                                project,
                                "changed",
                                null,
                                "OWNER_REQUEST",
                                "review",
                                g,
                                match(g),
                                key(),
                                "non-platform"),
                ApiErrorCode.ACCESS_DENIED);
        var receipt =
                service.intervene(
                        admin,
                        project,
                        "changed",
                        null,
                        "OWNER_REQUEST",
                        "review",
                        g,
                        match(g),
                        key(),
                        "intervention");
        assertThat(receipt.targetId()).isEqualTo(project);
        assertThat(service.profile(owner, project).name()).isEqualTo("changed");
        jdbc.sql("UPDATE laslog.projects SET deletion_executing=true WHERE project_id=:p")
                .param("p", project)
                .update();
        var claimed = guard(project);
        code(
                () ->
                        service.intervene(
                                admin,
                                project,
                                "blocked",
                                null,
                                "SECURITY_EVENT",
                                "review",
                                claimed,
                                match(claimed),
                                key(),
                                "claimed"),
                ApiErrorCode.PROJECT_READ_ONLY);
    }

    @Test
    void everyRequiredCreateEvidenceFailureRollsBackAndLeavesOriginalKeyAvailable() {
        for (String table :
                List.of(
                        "project_memberships",
                        "project_owners",
                        "project_changes",
                        "platform_audit_events",
                        "platform_notification_outbox",
                        "project_operations",
                        "project_operation_keys")) {
            String failure = "profile_fault_" + UUID.randomUUID().toString().replace("-", "");
            String key = key();
            var before = queries.list(owner, "MINE", 100, null).items();
            jdbc.sql(
                            "CREATE FUNCTION laslog."
                                    + failure
                                    + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'required create write unavailable'; END $$")
                    .update();
            jdbc.sql(
                            "CREATE TRIGGER "
                                    + failure
                                    + " BEFORE INSERT ON laslog."
                                    + table
                                    + " FOR EACH ROW EXECUTE FUNCTION laslog."
                                    + failure
                                    + "()")
                    .update();
            try {
                assertThatThrownBy(() -> service.create(owner, "原子创建", null, true, key, "fault"))
                        .isInstanceOf(org.springframework.dao.DataAccessException.class);
                assertThat(queries.list(owner, "MINE", 100, null).items()).isEqualTo(before);
                code(() -> membership.status(owner, null, key), ApiErrorCode.RESOURCE_NOT_FOUND);
            } finally {
                jdbc.sql("DROP TRIGGER " + failure + " ON laslog." + table).update();
                jdbc.sql("DROP FUNCTION laslog." + failure + "()").update();
            }
            assertThat(service.create(owner, "原子创建", null, true, key, "retry").action())
                    .isEqualTo("PROJECT_CREATED");
        }
    }

    @Test
    void requiredProfileNoticeFailureRollsBackTextRevisionAndOriginalKey() {
        UUID project = create();
        var g = guard(project);
        String key = key(),
                failure = "profile_notice_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + failure
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='PROJECT_PROFILE_CHANGED' THEN RAISE EXCEPTION 'required profile notice unavailable'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + failure
                                + " BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog."
                                + failure
                                + "()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.intervene(
                                            admin,
                                            project,
                                            "must rollback",
                                            "summary",
                                            "OWNER_REQUEST",
                                            "review",
                                            g,
                                            match(g),
                                            key,
                                            "fault"))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.profile(owner, project).name()).isEqualTo("真实项目");
            assertThat(service.profile(owner, project).revision()).isEqualTo("0");
            code(() -> membership.status(admin, null, key), ApiErrorCode.RESOURCE_NOT_FOUND);
        } finally {
            jdbc.sql("DROP TRIGGER " + failure + " ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog." + failure + "()").update();
        }
        assertThat(
                        service.intervene(
                                        admin,
                                        project,
                                        "must rollback",
                                        "summary",
                                        "OWNER_REQUEST",
                                        "review",
                                        g,
                                        match(g),
                                        key,
                                        "retry")
                                .action())
                .isEqualTo("PROJECT_PROFILE_CHANGED");
    }

    @Test
    void finalCurrentDelegationRecheckRollsBackAProfileWriteIfAuthorityEndsDuringMutation() {
        UUID project = create();
        delegate(project, null);
        var g = guard(project);
        String key = key(),
                failure = "profile_reduce_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + failure
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN UPDATE laslog.project_administrator_assignments SET ended_at=NEW.updated_at WHERE project_id=NEW.project_id; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + failure
                                + " AFTER UPDATE OF name ON laslog.projects FOR EACH ROW EXECUTE FUNCTION laslog."
                                + failure
                                + "()")
                .update();
        try {
            code(
                    () ->
                            service.update(
                                    other,
                                    project,
                                    "must rollback",
                                    null,
                                    g,
                                    match(g),
                                    key,
                                    "late-reduction"),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
            assertThat(service.profile(owner, project).name()).isEqualTo("真实项目");
            assertThat(service.profile(owner, project).revision()).isEqualTo("0");
        } finally {
            jdbc.sql("DROP TRIGGER " + failure + " ON laslog.projects").update();
            jdbc.sql("DROP FUNCTION laslog." + failure + "()").update();
        }
        assertThat(
                        service.update(other, project, "accepted", null, g, match(g), key, "retry")
                                .outcome())
                .isEqualTo("SUCCEEDED");
    }

    @Test
    void administratorDeadlineAtActualCommitRollsBackTextAndPreservesOriginalKey() {
        UUID project = create();
        delegate(project, at.plusSeconds(10));
        var g = guard(project);
        service.profile(other, project);
        String key = key();
        wall.advanceAtNextCommit = at.plusSeconds(10);
        code(
                () ->
                        service.update(
                                other, project, "late", null, g, match(g), key, "commit-expiry"),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(wall.commitAdvanced).isTrue();
        assertThat(service.profile(owner, project).name()).isEqualTo("真实项目");
        assertThat(service.profile(owner, project).revision()).isEqualTo("0");
        code(() -> membership.status(other, null, key), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void replayCannotCommitAcrossItsOriginal24HourBoundary() {
        String key = key();
        var first = service.create(owner, "项目", null, true, key, "first");
        wall.current = at.plusSeconds(86399);
        service.profile(owner, first.projectId());
        wall.advanceAtNextCommit = at.plusSeconds(86400);
        code(
                () -> service.create(owner, "项目", null, true, key, "deadline-replay"),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(wall.commitAdvanced).isTrue();
        code(
                () -> service.create(owner, "项目", null, true, key, "expired-replay"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void creationRestrictionExpiresAtItsOriginalDeadlineWithoutAWorker() {
        jdbc.sql(
                        "INSERT INTO laslog.project_creation_restrictions(principal_id,imposed,restriction_until,revision,reason,updated_at) VALUES(:u,true,:until,1,'fixture',:at)")
                .param("u", id(owner))
                .param("until", at.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        String key = key();
        code(
                () -> service.create(owner, "项目", null, true, key, "restricted"),
                ApiErrorCode.PROJECT_CREATION_SUSPENDED);
        wall.current = at.plusSeconds(10);
        assertThat(service.create(owner, "项目", null, true, key, "expired-restriction").action())
                .isEqualTo("PROJECT_CREATED");
    }

    @Test
    void ordinaryRoleCapabilityCannotBecomeAProfileAdministrationSource() {
        UUID project = create(), role = UUID.randomUUID();
        var g = guard(project);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_roles(role_id,project_id,name) VALUES(:r,:p,'Ordinary fixture role')")
                .param("r", role)
                .param("p", project)
                .update();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "INSERT INTO laslog.project_role_capabilities(role_id,capability) VALUES(:r,'project.profile.update')")
                                        .param("r", role)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        jdbc.sql(
                        "INSERT INTO laslog.project_role_capabilities(role_id,capability) VALUES(:r,'project.work.edit')")
                .param("r", role)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_role_assignments(assignment_id,project_id,principal_id,role_id,created_at) VALUES(:a,:p,:u,:r,:at)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("r", role)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(queries.authority(other, project).profileUpdate()).isFalse();
        code(
                () ->
                        service.update(
                                other,
                                project,
                                "forbidden",
                                null,
                                g,
                                match(g),
                                key(),
                                "ordinary-role"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void updateUsesSameCanonicalUnicodeRulesAndStoresNoMarkupInterpretation() {
        UUID project = create();
        var g = guard(project);
        String key = key();
        code(
                () ->
                        service.update(
                                owner, project, "\u2028项目", null, g, match(g), key(), "hard-break"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () -> service.update(owner, project, "\u00a0", null, g, match(g), key(), "blank"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "😀".repeat(65),
                                null,
                                g,
                                match(g),
                                key(),
                                "name-limit"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.update(
                                owner,
                                project,
                                "ok",
                                "😀".repeat(501),
                                g,
                                match(g),
                                key(),
                                "summary-limit"),
                ApiErrorCode.INVALID_REQUEST);
        var changed =
                service.update(
                        owner,
                        project,
                        "\u2003👩‍💻 <script>'\"\u2003",
                        "第一\r第二\r\n第三",
                        g,
                        match(g),
                        key,
                        "edit");
        var profile = service.profile(other, project);
        assertThat(profile.name()).isEqualTo("👩‍💻 <script>'\"");
        assertThat(profile.summary()).isEqualTo("第一\n第二\n第三");
        assertThat(
                        service.update(
                                        owner,
                                        project,
                                        "👩‍💻 <script>'\"",
                                        "第一\n第二\n第三",
                                        g,
                                        match(g),
                                        key,
                                        "normalized-replay")
                                .operationId())
                .isEqualTo(changed.operationId());
    }

    @Test
    void privateProfileUsesCurrentMembershipAndInheritedPlatformReviewNotUuidKnowledge() {
        UUID project = create();
        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", project)
                .update();
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(service.profile(admin, project).projectId()).isEqualTo(project);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(service.profile(other, project).name()).isEqualTo("真实项目");
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", id(other))
                .update();
        code(() -> service.profile(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", id(admin))
                .update();
        code(() -> service.profile(admin, project), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void concurrentSamePrincipalIndependentLoginsCreateExactlyOneOriginalOperation()
            throws Exception {
        var secondLogin =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        owner.subject(),
                        "independent-create-" + key(),
                        at.plusSeconds(172800),
                        at.plusSeconds(259200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(172800)),
                                null,
                                Set.of()));
        var secondActor = new EntryActor(ISSUER, owner.subject(), secondLogin);
        String key = key();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                start.await();
                                return service.create(
                                        owner, "并发项目", null, true, key, "first-login");
                            });
            var second =
                    executor.submit(
                            () -> {
                                start.await();
                                return service.create(
                                        secondActor, "并发项目", null, true, key, "second-login");
                            });
            start.countDown();
            var a = first.get(20, java.util.concurrent.TimeUnit.SECONDS);
            var b = second.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(a.operationId()).isEqualTo(b.operationId());
            assertThat(a.projectId()).isEqualTo(b.projectId());
            assertThat(List.of(a.repeated(), b.repeated())).containsExactlyInAnyOrder(false, true);
            assertThat(queries.list(owner, "MINE", 100, null).items())
                    .extracting(ProjectQueryService.Summary::projectId)
                    .containsExactly(a.projectId());
            assertThat(queries.authority(secondActor, a.projectId()).relationship())
                    .isEqualTo("OWNER");
            assertThat(queries.members(owner, a.projectId(), 100, null).items())
                    .extracting(ProjectMember::principalId)
                    .containsExactly(id(owner));
            assertThat(membership.impact(owner, a.projectId(), id(owner)).administrator())
                    .isFalse();
        }
    }

    @Test
    void concurrentIndependentOwnerLoginsCannotOverwriteSameInspectedProfileVersion()
            throws Exception {
        UUID project = create();
        var inspected = guard(project);
        String expected = match(inspected);
        var secondLogin =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        owner.subject(),
                        "independent-profile-" + key(),
                        at.plusSeconds(172800),
                        at.plusSeconds(259200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(172800)),
                                null,
                                Set.of()));
        var secondActor = new EntryActor(ISSUER, owner.subject(), secondLogin);
        String firstKey = key(), secondKey = key();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    service.update(
                                            owner,
                                            project,
                                            "第一 <script>",
                                            "第一摘要",
                                            inspected,
                                            expected,
                                            firstKey,
                                            "first-login");
                                    return true;
                                } catch (ApiException denied) {
                                    assertThat(denied.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return false;
                                }
                            });
            var second =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    service.update(
                                            secondActor,
                                            project,
                                            "第二 \"项目\"",
                                            "第二摘要",
                                            inspected,
                                            expected,
                                            secondKey,
                                            "second-login");
                                    return true;
                                } catch (ApiException denied) {
                                    assertThat(denied.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return false;
                                }
                            });
            start.countDown();
            boolean firstWon = first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                    secondWon = second.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(List.of(firstWon, secondWon)).containsExactlyInAnyOrder(true, false);
            var actual = service.profile(other, project);
            assertThat(actual.revision()).isEqualTo("1");
            assertThat(actual.name()).isEqualTo(firstWon ? "第一 <script>" : "第二 \"项目\"");
            assertThat(actual.summary()).isEqualTo(firstWon ? "第一摘要" : "第二摘要");
        }
    }
}
