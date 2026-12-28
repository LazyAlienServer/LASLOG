package org.las.log.work;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.decimal;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.ids;
import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.isPlatformRoute;
import static org.las.log.api.BrowserRequest.key;
import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.match;
import static org.las.log.api.BrowserRequest.nullable;
import static org.las.log.api.BrowserRequest.nullableId;
import static org.las.log.api.BrowserRequest.optionalIds;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.text;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserRequest.version;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.BrowserResponse.versioned;
import static org.las.log.api.RequestIdFilter.requestId;
import static org.las.log.work.WorkInterventionRequest.INTERVENTION_FIELDS;
import static org.las.log.work.WorkInterventionRequest.intervention;
import static org.las.log.work.WorkInterventionRequest.interventionFields;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.reference.ReferenceTargetRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@BrowserAuthorityErrors
@RestController
public final class WorkController {
    private final BrowserSessionAccess browserSession;
    private static final JsonMapper QUERY_JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final WorkService service;
    private final WorkAuthoring authoring;
    private final WorkQueries reads;
    private final WorkAuditService audit;
    private final WorkCatalogue catalogue;

    public WorkController(
            WorkService service,
            WorkAuthoring authoring,
            WorkQueries reads,
            WorkAuditService audit,
            BrowserSessionAccess browserSession,
            WorkCatalogue catalogue) {
        this.browserSession = browserSession;
        this.service = service;
        this.authoring = authoring;
        this.reads = reads;
        this.audit = audit;
        this.catalogue = catalogue;
    }

    @GetMapping("/api/v1/works/{w}/audit")
    ResponseEntity<?> audit(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor");
        return response(
                request,
                audit.list(
                        browserSession.actor(request, auth),
                        uuid(w),
                        limit(request),
                        request.getParameter("cursor")));
    }

    @PostMapping(value = "/api/v1/works", consumes = "application/json")
    ResponseEntity<?> create(
            @RequestBody JsonNode body, HttpServletRequest request, Authentication auth) {
        queries(request);
        fields(
                body,
                withTags(body, "ownerType", "projectId", "title", "summary", "body", "confirmed"));
        return created(
                request,
                authoring.create(
                        browserSession.actor(request, auth),
                        new WorkAuthoring.Create(
                                text(body, "ownerType"),
                                nullableId(body, "projectId"),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed"),
                                tags(body)),
                        key(request),
                        requestId(request),
                        null));
    }

    @PostMapping(
            value = "/api/v1/platform/projects/{p}/work-interventions",
            consumes = "application/json")
    ResponseEntity<?> projectCreate(
            @PathVariable String p,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(
                body,
                INTERVENTION_FIELDS,
                withTags(body, "ownerType", "projectId", "title", "summary", "body", "confirmed"));
        if (!"PROJECT".equals(text(body, "ownerType"))
                || !uuid(p).equals(nullableId(body, "projectId"))) invalid();
        return created(
                request,
                authoring.create(
                        browserSession.actor(request, auth),
                        new WorkAuthoring.Create(
                                "PROJECT",
                                uuid(p),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed"),
                                tags(body)),
                        key(request),
                        requestId(request),
                        intervention(body, true)));
    }

    @GetMapping("/api/v1/works")
    ResponseEntity<?> list(HttpServletRequest request, Authentication auth) {
        queries(request, "relationship", "ownerType", "ownerId", "state", "limit", "cursor");
        String owner = request.getParameter("ownerId");
        return response(
                request,
                reads.list(
                        browserSession.actor(request, auth),
                        new WorkQueries.ListQuery(
                                request.getParameter("relationship"),
                                request.getParameter("ownerType"),
                                owner == null ? null : uuid(owner),
                                request.getParameter("state"),
                                limit(request),
                                request.getParameter("cursor"))));
    }

    @GetMapping("/api/v1/platform/works")
    ResponseEntity<?> platformList(HttpServletRequest request, Authentication auth) {
        queries(
                request,
                "q",
                "ownerType",
                "project",
                "author",
                "state",
                "visibility",
                "updatedFrom",
                "updatedBefore",
                "limit",
                "cursor");
        return response(
                request,
                catalogue.platformList(
                        browserSession.actor(request, auth),
                        new WorkCatalogue.GovernanceQuery(
                                request.getParameter("q"),
                                request.getParameter("ownerType"),
                                optionalId(request, "project"),
                                optionalId(request, "author"),
                                request.getParameter("state"),
                                request.getParameter("visibility"),
                                updatedBound(request, "updatedFrom"),
                                updatedBound(request, "updatedBefore"),
                                limit(request),
                                request.getParameter("cursor"))));
    }

    private static java.time.Instant updatedBound(HttpServletRequest request, String field) {
        String value = request.getParameter(field);
        if (value == null) return null;
        try {
            if (!value.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(?:\\.\\d{1,6})?Z"))
                invalid();
            return java.time.Instant.parse(value);
        } catch (java.time.DateTimeException failure) {
            invalid();
            return null;
        }
    }

    @GetMapping("/api/v1/works/catalogue")
    ResponseEntity<?> catalogue(HttpServletRequest request, Authentication auth) {
        queries(
                request,
                "relationship",
                "state",
                "project",
                "author",
                "person",
                "q",
                "tags",
                "tagMatch",
                "sort",
                "limit",
                "cursor",
                "anchor");
        var tags = request.getParameter("tags");
        return response(
                request,
                catalogue.list(
                        browserSession.actor(request, auth),
                        new WorkCatalogue.Query(
                                request.getParameter("relationship"),
                                request.getParameter("state"),
                                optionalId(request, "project"),
                                request.getParameter("author"),
                                optionalId(request, "person"),
                                request.getParameter("q"),
                                tags == null ? List.of() : parseTags(tags),
                                request.getParameter("tagMatch"),
                                request.getParameter("sort"),
                                limit(request),
                                request.getParameter("cursor"),
                                optionalId(request, "anchor"))));
    }

    @GetMapping("/api/v1/works/catalogue/tags")
    ResponseEntity<?> tagSuggestions(HttpServletRequest request, Authentication auth) {
        queries(request, "q", "project", "person", "state");
        return response(
                request,
                Map.of(
                        "items",
                        catalogue.suggest(
                                browserSession.actor(request, auth),
                                request.getParameter("q"),
                                optionalId(request, "project"),
                                optionalId(request, "person"),
                                request.getParameter("state"))));
    }

    @GetMapping("/api/v1/works/{w}/tags")
    ResponseEntity<?> tags(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        var result = reads.tags(browserSession.actor(request, auth), uuid(w));
        return versioned(result, result.version());
    }

    private static UUID optionalId(HttpServletRequest request, String name) {
        var value = request.getParameter(name);
        return value == null ? null : uuid(value);
    }

    private static List<String> parseTags(String query) {
        if (query.length() > 1024) invalid();
        try {
            return tagArray(QUERY_JSON.readTree(query));
        } catch (tools.jackson.core.JacksonException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static String[] withTags(JsonNode body, String... fields) {
        if (body == null || !body.has("tags")) return fields;
        var additional = Arrays.copyOf(fields, fields.length + 1);
        additional[fields.length] = "tags";
        return additional;
    }

    private static List<String> tags(JsonNode body) {
        return body.has("tags") ? tagArray(body.get("tags")) : null;
    }

    private static List<String> tagArray(JsonNode tags) {
        if (tags == null || !tags.isArray() || tags.size() > 5) invalid();
        var values = new ArrayList<String>(tags.size());
        for (var value : tags) {
            if (!value.isString()) invalid();
            values.add(value.stringValue());
        }
        return List.copyOf(values);
    }

    @GetMapping("/api/v1/works/{w}")
    ResponseEntity<?> detail(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        var result = reads.detail(browserSession.actor(request, auth), uuid(w));
        return versioned(result, result.version());
    }

    @GetMapping("/api/v1/works/{w}/content")
    ResponseEntity<?> body(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "view");
        var actor = browserSession.actor(request, auth);
        var id = uuid(w);
        return switch (requiredQuery(request, "view")) {
            case "reader" -> response(request, reads.readerBody(actor, id));
            case "author" -> response(request, reads.authorBody(actor, id));
            default -> throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        };
    }

    @PostMapping(value = "/api/v1/works/{w}/reference-targets", consumes = "application/json")
    ResponseEntity<?> referenceTargets(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                authoring.referenceTargets(
                        browserSession.actor(request, auth),
                        uuid(w),
                        ReferenceTargetRequest.parse(body)));
    }

    @GetMapping("/api/v1/works/{w}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "version");
        return response(
                request,
                authoring.publicationMentions(
                        browserSession.actor(request, auth),
                        uuid(w),
                        decimal(requiredQuery(request, "version"))));
    }

    @PostMapping(value = "/api/v1/works/{w}/publication-mentions", consumes = "application/json")
    ResponseEntity<?> editPublicationMentions(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, "version", "users");
        var users = ids(body, "users");
        var distinct = Set.copyOf(users);
        if (users.isEmpty() || users.size() > 100 || distinct.size() != users.size()) invalid();
        return response(
                request,
                authoring.editPublicationMentions(
                        browserSession.actor(request, auth),
                        uuid(w),
                        version(body, "version"),
                        distinct));
    }

    @GetMapping("/api/v1/works/{w}/authority")
    ResponseEntity<?> authority(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, reads.authority(browserSession.actor(request, auth), uuid(w)));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/content",
                "/api/v1/platform/works/{w}/interventions/content"
            },
            consumes = "application/json")
    ResponseEntity<?> content(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var notify =
                optionalIds(
                        body,
                        "notifyMentions",
                        100,
                        interventionFields(isPlatformRoute(request)),
                        withTags(body, "version", "title", "summary", "body", "confirmed"));
        return response(
                request,
                authoring.content(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkAuthoring.Content(
                                version(body, "version"),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed"),
                                tags(body),
                                notify),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/lifecycle",
                "/api/v1/platform/works/{w}/interventions/lifecycle"
            },
            consumes = "application/json")
    ResponseEntity<?> lifecycle(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var notify =
                optionalIds(
                        body,
                        "notifyMentions",
                        100,
                        interventionFields(isPlatformRoute(request)),
                        "version",
                        "action",
                        "confirmed");
        return response(
                request,
                service.lifecycle(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkService.Lifecycle(
                                version(body, "version"),
                                text(body, "action"),
                                bool(body, "confirmed"),
                                notify),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/visibility",
                "/api/v1/platform/works/{w}/interventions/visibility"
            },
            consumes = "application/json")
    ResponseEntity<?> visibility(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(
                body,
                interventionFields(isPlatformRoute(request)),
                "version",
                "visibility",
                "confirmed");
        return response(
                request,
                service.visibility(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkService.Visibility(
                                version(body, "version"),
                                text(body, "visibility"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/visitor-admission",
                "/api/v1/platform/works/{w}/interventions/visitor-admission"
            },
            consumes = "application/json")
    ResponseEntity<?> admission(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(
                body,
                interventionFields(isPlatformRoute(request)),
                "version",
                "enabled",
                "confirmed");
        return response(
                request,
                service.visitorAdmission(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkService.VisitorAdmission(
                                version(body, "version"),
                                bool(body, "enabled"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @GetMapping("/api/v1/me/work-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(
                request, service.operationByKey(browserSession.actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/work-operations/{operation}")
    ResponseEntity<?> operation(
            @PathVariable String operation, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(
                request, service.operation(browserSession.actor(request, auth), uuid(operation)));
    }
}
