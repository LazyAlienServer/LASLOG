package org.las.log.poll;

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
import static org.las.log.api.RequestIdFilter.requestId;
import static org.las.log.poll.PollInterventionRequest.intervention;
import static org.las.log.poll.PollInterventionRequest.interventionFields;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.bulletin.BulletinQuery;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.reference.ReferenceTargetRequest;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@BrowserAuthorityErrors
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class PollController {
    private final BrowserSessionAccess browserSession;
    private final PollService service;
    private final PollBallotQueries ballots;
    private final PollBallotCommands ballotCommands;
    private final PollOperations operations;

    public PollController(
            PollService service,
            PollBallotQueries ballots,
            PollBallotCommands ballotCommands,
            PollOperations operations,
            BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
        this.service = service;
        this.ballots = ballots;
        this.ballotCommands = ballotCommands;
        this.operations = operations;
    }

    @GetMapping("/api/v1/me/poll-operations/{id}")
    ResponseEntity<?> operation(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, operations.operation(browserSession.actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/me/poll-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, operations.byKey(browserSession.actor(r, a), key(r)));
    }

    @PostMapping(
            value = {"/api/v1/polls", "/api/v1/platform/poll-interventions"},
            consumes = "application/json")
    ResponseEntity<?> create(@RequestBody JsonNode b, HttpServletRequest r, Authentication a) {
        queries(r);
        var body = createBody(b, isPlatformRoute(r), false);
        return created(
                r,
                service.create(
                        browserSession.actor(r, a),
                        body,
                        key(r),
                        requestId(r),
                        intervention(b, isPlatformRoute(r))));
    }

    @GetMapping("/api/v1/polls/{id}")
    ResponseEntity<?> detail(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        var data = service.detail(browserSession.actor(r, a), uuid(id));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(PollService.representationTag(data))
                .body(ApiResponse.versioned(data));
    }

    @GetMapping("/api/v1/polls/{id}/content")
    ResponseEntity<?> content(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.readerBody(browserSession.actor(r, a), uuid(id)));
    }

    @PostMapping(value = "/api/v1/polls/{id}/reference-targets", consumes = "application/json")
    ResponseEntity<?> referenceTargets(
            @PathVariable String id,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                service.referenceTargets(
                        browserSession.actor(request, auth),
                        uuid(id),
                        ReferenceTargetRequest.parse(body)));
    }

    @GetMapping("/api/v1/polls/{id}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "version");
        return response(
                r,
                service.publicationMentions(
                        browserSession.actor(r, a),
                        uuid(id),
                        decimal(requiredQuery(r, "version"))));
    }

    @GetMapping("/api/v1/polls/{id}/authority")
    ResponseEntity<?> authority(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.availability(browserSession.actor(r, a), uuid(id)));
    }

    @PostMapping(
            value = {
                "/api/v1/polls/{id}/commands",
                "/api/v1/platform/polls/{id}/interventions/commands"
            },
            consumes = "application/json")
    ResponseEntity<?> command(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        var notify =
                optionalIds(
                        b,
                        "notifyMentions",
                        100,
                        isPlatformRoute(r) ? List.of("context", "interventionReason") : List.of(),
                        "version",
                        "action",
                        "deadline",
                        "reason",
                        "confirmed");
        var context =
                isPlatformRoute(r)
                        ? new org.las.log.project.ProjectAuthority.InterventionContext(
                                text(b, "context"), text(b, "interventionReason"))
                        : null;
        return response(
                r,
                service.lifecycle(
                        browserSession.actor(r, a),
                        uuid(id),
                        text(b, "action"),
                        version(b, "version"),
                        match(r),
                        instant(b, "deadline"),
                        nullable(b, "reason"),
                        bool(b, "confirmed"),
                        key(r),
                        requestId(r),
                        context,
                        notify));
    }

    @PostMapping(value = "/api/v1/polls/{id}/ballots", consumes = "application/json")
    ResponseEntity<?> ballot(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, "optionIds", "abstention", "withdraw", "confirmed");
        key(r);
        return response(
                r,
                ballotCommands.vote(
                        browserSession.actor(r, a),
                        uuid(id),
                        ids(b, "optionIds"),
                        bool(b, "abstention"),
                        bool(b, "withdraw"),
                        bool(b, "confirmed"),
                        key(r),
                        requestId(r)));
    }

    @GetMapping("/api/v1/polls/{id}/ballots/self")
    ResponseEntity<?> own(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, ballots.ownBallot(browserSession.actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/polls/{id}/results")
    ResponseEntity<?> results(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, ballots.results(browserSession.actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/polls")
    ResponseEntity<?> list(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId", "archived", "limit", "cursor", "view");
        String scope = r.getParameter("scopeId");
        String kind = requiredQuery(r, "scopeKind");
        String view = r.getParameter("view");
        if (view != null) {
            if (!view.equals("SERVER_OVERVIEW")
                    || !kind.equals("SERVER")
                    || scope == null
                    || r.getParameterMap().size() != 3)
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return response(r, service.serverOverview(browserSession.actor(r, a), uuid(scope)));
        }
        return response(
                r,
                service.list(
                        browserSession.actor(r, a),
                        kind,
                        scope == null ? null : uuid(scope),
                        "true".equals(r.getParameter("archived")),
                        limit(r),
                        r.getParameter("cursor")));
    }

    @GetMapping("/api/v1/polls/browse")
    ResponseEntity<?> browse(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r);
        return response(r, service.center(browserSession.actor(r, a), query, false));
    }

    @GetMapping("/api/v1/polls/manageable")
    ResponseEntity<?> manageable(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r);
        return response(r, service.center(browserSession.actor(r, a), query, true));
    }

    @GetMapping("/api/v1/polls/creation-scope")
    ResponseEntity<?> creationScope(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId");
        String scope = r.getParameter("scopeId");
        return response(
                r,
                Map.of(
                        "canManage",
                        service.creationScope(
                                browserSession.actor(r, a),
                                requiredQuery(r, "scopeKind"),
                                scope == null ? null : uuid(scope))));
    }

    @GetMapping("/api/v1/polls/{id}/ballots/named")
    ResponseEntity<?> named(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "limit", "cursor");
        return response(
                r,
                ballots.named(
                        browserSession.actor(r, a), uuid(id), limit(r), r.getParameter("cursor")));
    }

    @GetMapping("/api/v1/me/pending-decisions")
    ResponseEntity<?> pending(HttpServletRequest r, Authentication a) {
        queries(r, "limit", "cursor");
        return response(
                r,
                service.pendingDecisions(
                        browserSession.actor(r, a), limit(r), r.getParameter("cursor")));
    }

    @PutMapping(
            value = {"/api/v1/polls/{id}/draft", "/api/v1/platform/polls/{id}/interventions/draft"},
            consumes = "application/json")
    ResponseEntity<?> draft(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        return response(
                r,
                service.saveDraft(
                        browserSession.actor(r, a),
                        uuid(id),
                        createBody(b, isPlatformRoute(r), true),
                        version(b, "version"),
                        match(r),
                        key(r),
                        requestId(r),
                        intervention(b, isPlatformRoute(r))));
    }

    @DeleteMapping(
            value = {"/api/v1/polls/{id}/draft", "/api/v1/platform/polls/{id}/interventions/draft"},
            consumes = "application/json")
    ResponseEntity<?> delete(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, interventionFields(isPlatformRoute(r)), "version", "confirmed");
        return response(
                r,
                service.deleteDraft(
                        browserSession.actor(r, a),
                        uuid(id),
                        version(b, "version"),
                        match(r),
                        bool(b, "confirmed"),
                        key(r),
                        requestId(r),
                        intervention(b, isPlatformRoute(r))));
    }

    private static PollService.Create createBody(JsonNode b, boolean intervention, boolean edit) {
        var names =
                new ArrayList<>(
                        List.of(
                                "scopeKind",
                                "scopeId",
                                "title",
                                "description",
                                "privacy",
                                "selectionMode",
                                "maxSelections",
                                "abstention",
                                "resultVisibility",
                                "outcomeType",
                                "quorum",
                                "ratioNumerator",
                                "ratioDenominator",
                                "visitorAdmission",
                                "visitorVoting",
                                "deadline",
                                "options",
                                "notifyEligible",
                                "confirmed"));
        if (edit) names.add("version");
        fields(b, interventionFields(intervention), names.toArray(String[]::new));
        return new PollService.Create(
                text(b, "scopeKind"),
                nullableId(b, "scopeId"),
                text(b, "title"),
                text(b, "description"),
                text(b, "privacy"),
                text(b, "selectionMode"),
                Math.toIntExact(version(b, "maxSelections")),
                bool(b, "abstention"),
                text(b, "resultVisibility"),
                text(b, "outcomeType"),
                number(b, "quorum"),
                number(b, "ratioNumerator"),
                number(b, "ratioDenominator"),
                bool(b, "visitorAdmission"),
                bool(b, "visitorVoting"),
                instant(b, "deadline"),
                strings(b, "options"),
                bool(b, "notifyEligible"),
                bool(b, "confirmed"));
    }

    private static Long number(JsonNode b, String f) {
        String value = nullable(b, f);
        return value == null ? null : decimal(value);
    }

    private static Instant instant(JsonNode b, String f) {
        String value = nullable(b, f);
        try {
            return value == null ? null : Instant.parse(value);
        } catch (java.time.DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static List<String> strings(JsonNode b, String f) {
        var array = b.get(f);
        if (array == null || !array.isArray()) invalid();
        var values = new ArrayList<String>();
        for (var item : array) {
            if (!item.isString()) invalid();
            values.add(item.stringValue());
        }
        return List.copyOf(values);
    }

    private static BulletinQuery bulletinQuery(HttpServletRequest request) {
        queries(request, "scopeKind", "scopeId", "q", "sort", "archived", "state", "page", "limit");
        String id = request.getParameter("scopeId");
        String archived = request.getParameter("archived");
        if (archived != null && !archived.equals("true") && !archived.equals("false")) invalid();
        return new BulletinQuery(
                request.getParameter("scopeKind"),
                id == null ? null : uuid(id),
                request.getParameter("q"),
                request.getParameter("sort"),
                "true".equals(archived),
                request.getParameter("state"),
                null,
                NumberedPageParameters.parse(
                        request.getParameter("page"), request.getParameter("limit")));
    }
}
