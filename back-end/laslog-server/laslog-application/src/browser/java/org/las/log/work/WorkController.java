package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@RestController
public final class WorkController extends WorkHttp {
    private static final JsonMapper QUERY_JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final WorkService service;
    private final WorkQueries reads;
    private final WorkAuditService audit;
    private final WorkCatalogue catalogue;

    public WorkController(
            WorkService service,
            WorkQueries reads,
            WorkAuditService audit,
            BrowserSessionAccess browserSession,
            WorkCatalogue catalogue) {
        super(browserSession);
        this.service = service;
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
                        actor(request, auth), uuid(w), limit(request), query(request, "cursor")));
    }

    @PostMapping(value = "/api/v1/works", consumes = "application/json")
    ResponseEntity<?> create(
            @RequestBody JsonNode body, HttpServletRequest request, Authentication auth) {
        queries(request);
        fields(
                body,
                false,
                withTags(body, "ownerType", "projectId", "title", "summary", "body", "confirmed"));
        return created(
                request,
                service.create(
                        actor(request, auth),
                        new WorkService.Create(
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
                true,
                withTags(body, "ownerType", "projectId", "title", "summary", "body", "confirmed"));
        if (!"PROJECT".equals(text(body, "ownerType"))
                || !uuid(p).equals(nullableId(body, "projectId"))) invalid();
        return created(
                request,
                service.create(
                        actor(request, auth),
                        new WorkService.Create(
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
        String owner = query(request, "ownerId");
        return response(
                request,
                reads.list(
                        actor(request, auth),
                        new WorkQueries.ListQuery(
                                query(request, "relationship"),
                                query(request, "ownerType"),
                                owner == null ? null : uuid(owner),
                                query(request, "state"),
                                limit(request),
                                query(request, "cursor"))));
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
                        actor(request, auth),
                        new WorkCatalogue.GovernanceQuery(
                                query(request, "q"),
                                query(request, "ownerType"),
                                optionalId(request, "project"),
                                optionalId(request, "author"),
                                query(request, "state"),
                                query(request, "visibility"),
                                updatedBound(request, "updatedFrom"),
                                updatedBound(request, "updatedBefore"),
                                limit(request),
                                query(request, "cursor"))));
    }

    private static java.time.Instant updatedBound(HttpServletRequest request, String field) {
        String value = query(request, field);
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
        var tags = query(request, "tags");
        return response(
                request,
                catalogue.list(
                        actor(request, auth),
                        new WorkCatalogue.Query(
                                query(request, "relationship"),
                                query(request, "state"),
                                optionalId(request, "project"),
                                query(request, "author"),
                                optionalId(request, "person"),
                                query(request, "q"),
                                tags == null ? List.of() : parseTags(tags),
                                query(request, "tagMatch"),
                                query(request, "sort"),
                                limit(request),
                                query(request, "cursor"),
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
                                actor(request, auth),
                                query(request, "q"),
                                optionalId(request, "project"),
                                optionalId(request, "person"),
                                query(request, "state"))));
    }

    @GetMapping("/api/v1/works/{w}/tags")
    ResponseEntity<?> tags(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        var result = reads.tags(actor(request, auth), uuid(w));
        return versioned(result, result.version());
    }

    private static UUID optionalId(HttpServletRequest request, String name) {
        var value = query(request, name);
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
        var result = reads.detail(actor(request, auth), uuid(w));
        return versioned(result, result.version());
    }

    @GetMapping("/api/v1/works/{w}/content")
    ResponseEntity<?> body(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "view");
        var actor = actor(request, auth);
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
                service.referenceTargets(actor(request, auth), uuid(w), referenceKeys(body)));
    }

    @GetMapping("/api/v1/works/{w}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "version");
        return response(
                request,
                service.publicationMentions(
                        actor(request, auth), uuid(w), decimal(requiredQuery(request, "version"))));
    }

    @PostMapping(value = "/api/v1/works/{w}/publication-mentions", consumes = "application/json")
    ResponseEntity<?> editPublicationMentions(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, false, "version", "users");
        var users = ids(body, "users");
        var distinct = Set.copyOf(users);
        if (users.isEmpty() || users.size() > 100 || distinct.size() != users.size()) invalid();
        return response(
                request,
                service.editPublicationMentions(
                        actor(request, auth), uuid(w), version(body, "version"), distinct));
    }

    @GetMapping("/api/v1/works/{w}/authority")
    ResponseEntity<?> authority(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, reads.authority(actor(request, auth), uuid(w)));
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
                        platform(request),
                        "notifyMentions",
                        withTags(body, "version", "title", "summary", "body", "confirmed"));
        return response(
                request,
                service.content(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Content(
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
                        intervention(body, platform(request))));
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
                        platform(request),
                        "notifyMentions",
                        "version",
                        "action",
                        "confirmed");
        return response(
                request,
                service.lifecycle(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Lifecycle(
                                version(body, "version"),
                                text(body, "action"),
                                bool(body, "confirmed"),
                                notify),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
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
        fields(body, platform(request), "version", "visibility", "confirmed");
        return response(
                request,
                service.visibility(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Visibility(
                                version(body, "version"),
                                text(body, "visibility"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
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
        fields(body, platform(request), "version", "enabled", "confirmed");
        return response(
                request,
                service.visitorAdmission(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.VisitorAdmission(
                                version(body, "version"),
                                bool(body, "enabled"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @GetMapping("/api/v1/me/work-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.operationByKey(actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/work-operations/{operation}")
    ResponseEntity<?> operation(
            @PathVariable String operation, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.operation(actor(request, auth), uuid(operation)));
    }
}
