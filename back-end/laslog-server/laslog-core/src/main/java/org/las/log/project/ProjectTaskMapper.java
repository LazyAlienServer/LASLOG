package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.CandidateSearch;

@Mapper
public interface ProjectTaskMapper {
    record SearchRow(
            UUID projectId,
            UUID taskId,
            String title,
            String projectName,
            String state,
            int rank,
            Instant authorityUntil) {}

    List<SearchRow> searchAuthorized(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean member,
            @Param("platformAdmin") boolean admin,
            @Param("at") Instant at,
            @Param("search") SearchTerms search,
            @Param("limit") int limit,
            @Param("offset") long offset);

    long countAuthorizedSearch(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean member,
            @Param("platformAdmin") boolean admin,
            @Param("at") Instant at,
            @Param("search") SearchTerms search);

    List<UUID> pinSearch(@Param("rows") List<SearchRow> rows);

    record Progress(long revision, boolean manual, Integer manualPercent, Instant lastActivity) {}

    record Stage(
            UUID stageId,
            String title,
            String description,
            int position,
            boolean primary,
            Instant completedAt) {}

    record Totals(UUID stageId, long total, long completed) {}

    record PrimaryRow(
            UUID projectId,
            String projectType,
            Instant lastActivity,
            UUID stageId,
            String title,
            Instant completedAt,
            long stageTotal,
            long stageCompleted,
            long total,
            long completed,
            boolean manual,
            Integer manualPercent) {}

    record Task(
            UUID taskId,
            UUID stageId,
            UUID creatorId,
            String title,
            String description,
            int priority,
            String state,
            Instant deadline,
            Integer participantCap,
            Instant completedAt,
            UUID completedBy,
            String completionNote,
            Instant createdAt,
            Instant updatedAt,
            long revision) {}

    record ListRow(
            long total,
            UUID projectId,
            UUID taskId,
            UUID stageId,
            String title,
            Integer priority,
            String state,
            Instant deadline,
            Instant createdAt,
            Instant updatedAt,
            String businessStatus,
            String lifecycle,
            String projectName,
            String stageTitle,
            Boolean assigned) {}

    record Filter(
            UUID project,
            UUID ownProject,
            UUID principal,
            boolean platformMember,
            boolean platformAdmin,
            Instant at,
            String state,
            Integer priority,
            UUID stage,
            String query,
            String sort,
            String businessStatus,
            boolean archived,
            String relation,
            String due,
            boolean outstanding,
            boolean unassigned,
            boolean ungrouped,
            UUID assigneeMembership,
            UUID completedBy,
            boolean checkAssignment,
            int limit,
            long offset) {}

    record TaskFacts(
            UUID creatorId,
            String state,
            Integer participantCap,
            long activeCount,
            boolean assigned) {}

    record ParticipantLabel(
            UUID principalId,
            String handle,
            String displayName,
            boolean hasAvatar,
            boolean current) {}

    record Candidate(UUID principalId, String handle, String displayName, boolean hasAvatar) {}

    record EdgeRow(long total, UUID taskId, String title, String state) {}

    record Item(UUID itemId, String label, int position, boolean checked) {}

    record Assignment(UUID principalId, UUID membershipId, boolean current, boolean suppressed) {}

    boolean suppressed(UUID project);

    Progress progress(UUID project);

    List<Stage> stages(UUID project);

    Stage stage(@Param("project") UUID project, @Param("stage") UUID stage);

    List<PrimaryRow> primaryForPage(@Param("projects") List<UUID> projects);

    List<Totals> totals(UUID project);

    boolean ready(
            @Param("project") UUID project,
            @Param("stage") UUID stage,
            @Param("soleCompletedTask") UUID soleCompletedTask);

    List<UUID> readinessAudience(
            @Param("project") UUID project,
            @Param("issuer") String issuer,
            @Param("actor") UUID actor);

    record Ongoing(UUID projectId, long count) {}

    List<Ongoing> ongoingForPage(@Param("projects") List<UUID> projects);

    int advanceProgress(@Param("project") UUID project, @Param("activity") Instant activity);

    int mode(
            @Param("project") UUID project,
            @Param("manual") boolean manual,
            @Param("percent") Integer percent,
            @Param("at") Instant at);

    int insertStage(@Param("project") UUID project, @Param("stage") Stage stage);

    int updateStage(@Param("project") UUID project, @Param("stage") Stage stage);

    int clearPrimary(UUID project);

    int moveStage(
            @Param("project") UUID project,
            @Param("stage") UUID stage,
            @Param("from") int from,
            @Param("to") int to);

    int deleteStage(@Param("project") UUID project, @Param("stage") UUID stage);

    int closeStageGap(@Param("project") UUID project, @Param("position") int position);

    Task task(@Param("project") UUID project, @Param("task") UUID task);

    List<ListRow> page(Filter filter);

    TaskFacts taskFacts(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("principal") UUID principal);

    List<ParticipantLabel> participantLabels(
            @Param("project") UUID project, @Param("task") UUID task);

    List<Candidate> assignmentCandidates(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("search") CandidateSearch search,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<EdgeRow> edgePage(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("incoming") boolean incoming,
            @Param("limit") int limit,
            @Param("offset") long offset);

    int insertTask(@Param("project") UUID project, @Param("task") Task task);

    int updateTask(@Param("project") UUID project, @Param("task") Task task);

    int reviseTask(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("edited") Instant edited);

    int deleteTask(@Param("project") UUID project, @Param("task") UUID task);

    int reviseDependers(@Param("project") UUID project, @Param("task") UUID task);

    boolean stageOccupied(@Param("project") UUID project, @Param("stage") UUID stage);

    boolean stageExists(@Param("project") UUID project, @Param("stage") UUID stage);

    UUID membership(@Param("project") UUID project, @Param("principal") UUID principal);

    UUID eligibleMembership(@Param("project") UUID project, @Param("principal") UUID principal);

    List<Assignment> assignments(@Param("project") UUID project, @Param("task") UUID task);

    List<UUID> noticeAudience(
            @Param("project") UUID project,
            @Param("assignedTask") UUID assignedTask,
            @Param("direct") UUID direct,
            @Param("actor") UUID actor);

    int assign(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("membership") UUID membership);

    int unassign(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("membership") UUID membership);

    int clearEndedAssignments(@Param("project") UUID project, @Param("task") UUID task);

    List<UUID> suppressedAuthors(
            @Param("creator") UUID creator, @Param("completer") UUID completer);

    List<Item> checklist(@Param("project") UUID project, @Param("task") UUID task);

    int insertItem(
            @Param("project") UUID project, @Param("task") UUID task, @Param("item") Item item);

    int updateItem(
            @Param("project") UUID project, @Param("task") UUID task, @Param("item") Item item);

    int moveItem(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("item") UUID item,
            @Param("from") int from,
            @Param("to") int to);

    int deleteItem(
            @Param("project") UUID project, @Param("task") UUID task, @Param("item") UUID item);

    int closeItemGap(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("position") int position);

    List<UUID> dependencies(@Param("project") UUID project, @Param("task") UUID task);

    boolean dependencyCycle(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("prerequisite") UUID prerequisite);

    int addDependency(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("prerequisite") UUID prerequisite);

    int removeDependency(
            @Param("project") UUID project,
            @Param("task") UUID task,
            @Param("prerequisite") UUID prerequisite);

    boolean deletedByCreator(UUID operation);

    int writeReceipt(
            @Param("row") ProjectMembershipMapper.Operation row,
            @Param("creator") Boolean creator,
            @Param("notification") boolean notification);
}
