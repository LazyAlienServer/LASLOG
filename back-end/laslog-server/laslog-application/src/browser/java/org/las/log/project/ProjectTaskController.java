package org.las.log.project;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.project.ProjectTaskCommands.TaskSpec;
import org.las.log.project.ProjectTaskQueries.*;
import org.las.log.project.ProjectTaskWrite.Request;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@RequestMapping("/api/v1")
public final class ProjectTaskController {
    private static final Set<String> PROJECT_QUERY =
            Set.of(
                    "page",
                    "limit",
                    "q",
                    "sort",
                    "state",
                    "priority",
                    "stageId",
                    "due",
                    "completion",
                    "assignment",
                    "grouping",
                    "assignee",
                    "completedBy");
    private static final Set<String> MINE_QUERY =
            Set.of(
                    "page",
                    "limit",
                    "q",
                    "sort",
                    "state",
                    "priority",
                    "businessStatus",
                    "includeArchived",
                    "relation",
                    "projectId",
                    "due");
    private static final Set<String> CANDIDATE_QUERY = Set.of("limit", "cursor", "q");
    private static final Set<String> EDGE_QUERY = Set.of("direction", "page", "limit");

    private final ProjectTaskQueries queries;
    private final ProjectTaskCommands tasks;
    private final ProjectProgressCommands progress;
    private final BrowserSessionAccess browser;
    private final ApiErrorWriter errors;

    public ProjectTaskController(
            ProjectTaskQueries queries,
            ProjectTaskCommands tasks,
            ProjectProgressCommands progress,
            BrowserSessionAccess browser,
            ApiErrorWriter errors) {
        this.queries = queries;
        this.tasks = tasks;
        this.progress = progress;
        this.browser = browser;
        this.errors = errors;
    }

    @GetMapping("/projects/{project}/progress")
    ResponseEntity<?> progress(
            @PathVariable String project, HttpServletRequest r, Authentication a) {
        noQuery(r);
        return versioned(r, queries.progress(browser.actor(r, a), uuid(project)));
    }

    @GetMapping("/projects/{project}/progress/stages/{stage}/content")
    ResponseEntity<?> stageContent(
            @PathVariable String project,
            @PathVariable String stage,
            HttpServletRequest r,
            Authentication a) {
        contentQuery(r, Set.of("view"));
        return response(
                r,
                queries.stageContent(
                        browser.actor(r, a), uuid(project), uuid(stage), authorView(r)));
    }

    @GetMapping("/projects/{project}/progress/authority")
    ResponseEntity<?> progressAuthority(
            @PathVariable String project, HttpServletRequest r, Authentication a) {
        noQuery(r);
        return response(r, queries.progressAuthority(browser.actor(r, a), uuid(project)));
    }

    @GetMapping("/projects/{project}/tasks/{task}/content")
    ResponseEntity<?> taskContent(
            @PathVariable String project,
            @PathVariable String task,
            HttpServletRequest r,
            Authentication a) {
        contentQuery(r, Set.of("field", "view"));
        String field = r.getParameter("field");
        if (!field.equals("description") && !field.equals("completion")) invalid();
        return response(
                r,
                queries.taskContent(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        field.equals("completion"),
                        authorView(r)));
    }

    @GetMapping("/projects/{project}/tasks")
    ResponseEntity<?> list(@PathVariable String project, HttpServletRequest r, Authentication a) {
        var filter = filter(r, false);
        String assigned = r.getParameter("assignee"), completed = r.getParameter("completedBy");
        return response(
                r,
                queries.list(
                        browser.actor(r, a),
                        uuid(project),
                        filter,
                        assigned == null ? null : uuid(assigned),
                        completed == null ? null : uuid(completed)));
    }

    @GetMapping("/projects/tasks")
    ResponseEntity<?> search(HttpServletRequest r, Authentication a) {
        validateQuery(r, Set.of("q", "page", "limit"));
        return response(
                r,
                queries.search(
                        browser.actor(r, a),
                        org.las.log.api.text.SearchTerms.require(r.getParameter("q")),
                        page(r)));
    }

    @GetMapping("/me/tasks")
    ResponseEntity<?> mine(HttpServletRequest r, Authentication a) {
        return response(r, queries.mine(browser.actor(r, a), filter(r, true)));
    }

    @GetMapping("/projects/{project}/tasks/{task}")
    ResponseEntity<?> detail(
            @PathVariable String project,
            @PathVariable String task,
            HttpServletRequest r,
            Authentication a) {
        noQuery(r);
        return versioned(r, queries.detail(browser.actor(r, a), uuid(project), uuid(task)));
    }

    @GetMapping("/projects/{project}/tasks/{task}/authority")
    ResponseEntity<?> taskAuthority(
            @PathVariable String project,
            @PathVariable String task,
            HttpServletRequest r,
            Authentication a) {
        noQuery(r);
        return response(r, queries.taskAuthority(browser.actor(r, a), uuid(project), uuid(task)));
    }

    @GetMapping("/projects/{project}/tasks/{task}/assignment-candidates")
    ResponseEntity<?> assignmentCandidates(
            @PathVariable String project,
            @PathVariable String task,
            HttpServletRequest r,
            Authentication a) {
        validateQuery(r, CANDIDATE_QUERY);
        int limit = page(r).limit();
        return response(
                r,
                queries.assignmentCandidates(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        new PageParameters(limit, r.getParameter("cursor")),
                        r.getParameter("q")));
    }

    @GetMapping("/projects/{project}/tasks/{task}/authority/dependencies")
    ResponseEntity<?> edges(
            @PathVariable String project,
            @PathVariable String task,
            HttpServletRequest r,
            Authentication a) {
        validateQuery(r, EDGE_QUERY);
        var direction = choice(Direction.class, r.getParameter("direction"));
        return response(
                r,
                queries.edges(browser.actor(r, a), uuid(project), uuid(task), direction, page(r)));
    }

    @PostMapping("/projects/{project}/progress/mode")
    ResponseEntity<?> mode(
            @PathVariable String project,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.mode(
                        browser.actor(r, a),
                        uuid(project),
                        command(r, b, "manual", "percent"),
                        bool(b, "manual"),
                        nullableInt(b, "percent")));
    }

    @PostMapping("/projects/{project}/progress/stages")
    ResponseEntity<?> stageCreate(
            @PathVariable String project,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.create(
                        browser.actor(r, a),
                        uuid(project),
                        command(r, b, "title", "description"),
                        text(b, "title", false),
                        text(b, "description", true)));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/edit")
    ResponseEntity<?> stageEdit(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.edit(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(stage),
                        command(r, b, "title", "description"),
                        text(b, "title", false),
                        text(b, "description", true)));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/move")
    ResponseEntity<?> stageMove(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.move(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(stage),
                        command(r, b, "position"),
                        integer(b, "position")));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/primary")
    ResponseEntity<?> stagePrimary(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.primary(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(stage),
                        command(r, b, "primary"),
                        bool(b, "primary")));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/mark")
    ResponseEntity<?> stageMark(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.mark(
                        browser.actor(r, a), uuid(project), uuid(stage), command(r, b), true));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/reopen")
    ResponseEntity<?> stageReopen(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                progress.mark(
                        browser.actor(r, a), uuid(project), uuid(stage), command(r, b), false));
    }

    @PostMapping("/projects/{project}/progress/stages/{stage}/delete")
    ResponseEntity<?> stageDelete(
            @PathVariable String project,
            @PathVariable String stage,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r, progress.delete(browser.actor(r, a), uuid(project), uuid(stage), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks")
    ResponseEntity<?> create(
            @PathVariable String project,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.create(browser.actor(r, a), uuid(project), taskSpecCommand(r, b), spec(b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/edit")
    ResponseEntity<?> edit(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.edit(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        taskSpecCommand(r, b),
                        spec(b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/delete")
    ResponseEntity<?> delete(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r, tasks.delete(browser.actor(r, a), uuid(project), uuid(task), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/state")
    ResponseEntity<?> state(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.state(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        command(r, b, "state"),
                        choice(State.class, text(b, "state", false))));
    }

    @PostMapping("/projects/{project}/tasks/{task}/complete")
    ResponseEntity<?> complete(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.complete(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        command(r, b, "note"),
                        text(b, "note", true)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/reopen")
    ResponseEntity<?> reopen(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r, tasks.reopen(browser.actor(r, a), uuid(project), uuid(task), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/claim")
    ResponseEntity<?> claim(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r, tasks.claim(browser.actor(r, a), uuid(project), uuid(task), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/exit")
    ResponseEntity<?> exit(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r, tasks.exit(browser.actor(r, a), uuid(project), uuid(task), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/assignments/{principal}/assign")
    ResponseEntity<?> assign(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String principal,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.assign(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        command(r, b),
                        uuid(principal),
                        true));
    }

    @PostMapping("/projects/{project}/tasks/{task}/assignments/{principal}/remove")
    ResponseEntity<?> unassign(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String principal,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.assign(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        command(r, b),
                        uuid(principal),
                        false));
    }

    @PostMapping("/projects/{project}/tasks/{task}/checklist")
    ResponseEntity<?> itemCreate(
            @PathVariable String project,
            @PathVariable String task,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.createItem(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        command(r, b, "label"),
                        text(b, "label", false)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/checklist/{item}/edit")
    ResponseEntity<?> itemEdit(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String item,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.editItem(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        uuid(item),
                        command(r, b, "label"),
                        text(b, "label", false)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/checklist/{item}/move")
    ResponseEntity<?> itemMove(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String item,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.moveItem(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        uuid(item),
                        command(r, b, "position"),
                        integer(b, "position")));
    }

    @PostMapping("/projects/{project}/tasks/{task}/checklist/{item}/toggle")
    ResponseEntity<?> itemToggle(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String item,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.toggleItem(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        uuid(item),
                        command(r, b, "checked"),
                        bool(b, "checked")));
    }

    @PostMapping("/projects/{project}/tasks/{task}/checklist/{item}/delete")
    ResponseEntity<?> itemDelete(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String item,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.deleteItem(
                        browser.actor(r, a), uuid(project), uuid(task), uuid(item), command(r, b)));
    }

    @PostMapping("/projects/{project}/tasks/{task}/dependencies/{prerequisite}/add")
    ResponseEntity<?> dependencyAdd(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String prerequisite,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.dependency(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        uuid(prerequisite),
                        command(r, b),
                        true));
    }

    @PostMapping("/projects/{project}/tasks/{task}/dependencies/{prerequisite}/delete")
    ResponseEntity<?> dependencyDelete(
            @PathVariable String project,
            @PathVariable String task,
            @PathVariable String prerequisite,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        return response(
                r,
                tasks.dependency(
                        browser.actor(r, a),
                        uuid(project),
                        uuid(task),
                        uuid(prerequisite),
                        command(r, b),
                        false));
    }

    private static TaskFilter filter(HttpServletRequest r, boolean own) {
        validateQuery(r, own ? MINE_QUERY : PROJECT_QUERY);
        String stage = r.getParameter("stageId"), archived = r.getParameter("includeArchived");
        String project = r.getParameter("projectId");
        if (archived != null && !archived.equals("true") && !archived.equals("false")) invalid();
        return new TaskFilter(
                choice(State.class, r.getParameter("state")),
                choice(Priority.class, r.getParameter("priority")),
                stage == null ? null : uuid(stage),
                r.getParameter("q"),
                choice(Sort.class, r.getParameter("sort")),
                choice(BusinessStatus.class, r.getParameter("businessStatus")),
                "true".equals(archived),
                choice(OwnRelation.class, r.getParameter("relation")),
                project == null ? null : uuid(project),
                choice(Due.class, r.getParameter("due")),
                filterFlag(r, "completion", "OUTSTANDING"),
                filterFlag(r, "assignment", "UNASSIGNED"),
                filterFlag(r, "grouping", "UNGROUPED"),
                page(r));
    }

    private static boolean filterFlag(HttpServletRequest r, String name, String expected) {
        String value = r.getParameter(name);
        if (value == null) return false;
        if (!value.equals(expected)) invalid();
        return true;
    }

    private static NumberedPageParameters page(HttpServletRequest r) {
        return NumberedPageParameters.parse(r.getParameter("page"), r.getParameter("limit"));
    }

    private static void validateQuery(HttpServletRequest r, Set<String> keys) {
        if (r.getParameterMap().entrySet().stream()
                .anyMatch(e -> !keys.contains(e.getKey()) || e.getValue().length != 1)) invalid();
    }

    private static Request taskSpecCommand(HttpServletRequest r, JsonNode b) {
        return command(
                r, b, "title", "description", "priority", "stageId", "deadline", "participantCap");
    }

    private static TaskSpec spec(JsonNode b) {
        String deadline = text(b, "deadline", true), stage = text(b, "stageId", true);
        try {
            return new TaskSpec(
                    text(b, "title", false),
                    text(b, "description", true),
                    choice(Priority.class, text(b, "priority", false)),
                    stage == null ? null : uuid(stage),
                    deadline == null ? null : Instant.parse(deadline),
                    nullableInt(b, "participantCap"));
        } catch (DateTimeParseException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static Request command(HttpServletRequest r, JsonNode b, String... allowed) {
        noQuery(r);
        if (b == null || !b.isObject() || !bool(b, "confirmed")) invalid();
        var keys = Set.of(allowed);
        for (var e : b.properties())
            if (!e.getKey().equals("confirmed") && !keys.contains(e.getKey())) invalid();
        return new Request(
                header(r, "If-Match"), header(r, "Idempotency-Key"), RequestIdFilter.requestId(r));
    }

    private static String header(HttpServletRequest r, String name) {
        var values = Collections.list(r.getHeaders(name));
        if (values.size() > 1) invalid();
        return values.isEmpty() ? null : values.getFirst();
    }

    private static void contentQuery(HttpServletRequest request, Set<String> required) {
        var query = request.getParameterMap();
        if (!query.keySet().equals(required)
                || query.values().stream().anyMatch(values -> values.length != 1)) invalid();
    }

    private static boolean authorView(HttpServletRequest request) {
        String view = request.getParameter("view");
        if ("author".equals(view)) return true;
        if ("reader".equals(view)) return false;
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void noQuery(HttpServletRequest r) {
        if (!r.getParameterMap().isEmpty()) invalid();
    }

    private static boolean bool(JsonNode b, String name) {
        var value = b.get(name);
        if (value == null || !value.isBoolean()) invalid();
        return value.booleanValue();
    }

    private static String text(JsonNode b, String name, boolean optional) {
        var value = b.get(name);
        if (optional && (value == null || value.isNull())) return null;
        if (value == null || !value.isString()) invalid();
        return value.stringValue();
    }

    private static Integer nullableInt(JsonNode b, String name) {
        var value = b.get(name);
        if (value == null || value.isNull()) return null;
        if (!value.isIntegralNumber() || !value.canConvertToInt()) invalid();
        return value.intValue();
    }

    private static int integer(JsonNode b, String name) {
        var value = nullableInt(b, name);
        if (value == null) invalid();
        return value;
    }

    private static <E extends Enum<E>> E choice(Class<E> type, String text) {
        if (text == null) return null;
        try {
            return Enum.valueOf(type, text);
        } catch (IllegalArgumentException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static UUID uuid(String value) {
        if (!value.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static ResponseEntity<?> response(HttpServletRequest r, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, value));
    }

    private static ResponseEntity<?> versioned(HttpServletRequest r, Versioned<?> value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(value.etag())
                .body(ApiResponse.of(r, value.body()));
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest r, HttpServletResponse response) throws java.io.IOException {
        errors.write(r, response, BrowserSessionAccess.sessionError(r));
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    void sso(HttpServletRequest r, HttpServletResponse response) throws java.io.IOException {
        errors.write(r, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(DataAccessException.class)
    void persistence(HttpServletRequest r, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(r, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
