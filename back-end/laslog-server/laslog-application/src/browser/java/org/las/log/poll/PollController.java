package org.las.log.poll;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.work.WorkHttp;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class PollController extends WorkHttp {
    private final PollService service;
    private final PollBallotQueries ballots;

    public PollController(
            PollService service, PollBallotQueries ballots, BrowserSessionAccess browserSession) {
        super(browserSession);
        this.service = service;
        this.ballots = ballots;
    }

    @GetMapping("/api/v1/me/poll-operations/{id}")
    ResponseEntity<?> operation(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.operation(actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/me/poll-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.byKey(actor(r, a), key(r)));
    }

    @PostMapping(
            value = {"/api/v1/polls", "/api/v1/platform/poll-interventions"},
            consumes = "application/json")
    ResponseEntity<?> create(@RequestBody JsonNode b, HttpServletRequest r, Authentication a) {
        queries(r);
        var body = createBody(b, platform(r), false);
        return created(
                r,
                service.create(
                        actor(r, a), body, key(r), requestId(r), intervention(b, platform(r))));
    }

    @GetMapping("/api/v1/polls/{id}")
    ResponseEntity<?> detail(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        var data = service.detail(actor(r, a), uuid(id));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(PollService.representationTag(data))
                .body(ApiResponse.versioned(data));
    }

    @GetMapping("/api/v1/polls/{id}/content")
    ResponseEntity<?> content(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.readerBody(actor(r, a), uuid(id)));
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
                service.referenceTargets(actor(request, auth), uuid(id), referenceKeys(body)));
    }

    @GetMapping("/api/v1/polls/{id}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "version");
        return response(
                r,
                service.publicationMentions(
                        actor(r, a), uuid(id), decimal(requiredQuery(r, "version"))));
    }

    @GetMapping("/api/v1/polls/{id}/authority")
    ResponseEntity<?> authority(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.availability(actor(r, a), uuid(id)));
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
                platform(r)
                        ? optionalIds(
                                b,
                                false,
                                "notifyMentions",
                                "version",
                                "action",
                                "deadline",
                                "reason",
                                "confirmed",
                                "context",
                                "interventionReason")
                        : optionalIds(
                                b,
                                false,
                                "notifyMentions",
                                "version",
                                "action",
                                "deadline",
                                "reason",
                                "confirmed");
        var context =
                platform(r)
                        ? new org.las.log.project.ProjectAuthority.InterventionContext(
                                text(b, "context"), text(b, "interventionReason"))
                        : null;
        return response(
                r,
                service.lifecycle(
                        actor(r, a),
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
        fields(b, false, "optionIds", "abstention", "withdraw", "confirmed");
        key(r);
        return response(
                r,
                service.vote(
                        actor(r, a),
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
        return response(r, ballots.ownBallot(actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/polls/{id}/results")
    ResponseEntity<?> results(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, ballots.results(actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/polls")
    ResponseEntity<?> list(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId", "archived", "limit", "cursor", "view");
        String scope = query(r, "scopeId");
        String kind = requiredQuery(r, "scopeKind");
        String view = query(r, "view");
        if (view != null) {
            if (!view.equals("SERVER_OVERVIEW")
                    || !kind.equals("SERVER")
                    || scope == null
                    || r.getParameterMap().size() != 3)
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return response(r, service.serverOverview(actor(r, a), uuid(scope)));
        }
        return response(
                r,
                service.list(
                        actor(r, a),
                        kind,
                        scope == null ? null : uuid(scope),
                        "true".equals(query(r, "archived")),
                        limit(r),
                        query(r, "cursor")));
    }

    @GetMapping("/api/v1/polls/browse")
    ResponseEntity<?> browse(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r, false);
        return response(r, service.center(actor(r, a), query, false));
    }

    @GetMapping("/api/v1/polls/manageable")
    ResponseEntity<?> manageable(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r, false);
        return response(r, service.center(actor(r, a), query, true));
    }

    @GetMapping("/api/v1/polls/creation-scope")
    ResponseEntity<?> creationScope(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId");
        String scope = query(r, "scopeId");
        return response(
                r,
                Map.of(
                        "canManage",
                        service.creationScope(
                                actor(r, a),
                                requiredQuery(r, "scopeKind"),
                                scope == null ? null : uuid(scope))));
    }

    @GetMapping("/api/v1/polls/{id}/ballots/named")
    ResponseEntity<?> named(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "limit", "cursor");
        return response(r, ballots.named(actor(r, a), uuid(id), limit(r), query(r, "cursor")));
    }

    @GetMapping("/api/v1/me/pending-decisions")
    ResponseEntity<?> pending(HttpServletRequest r, Authentication a) {
        queries(r, "limit", "cursor");
        return response(r, service.pendingDecisions(actor(r, a), limit(r), query(r, "cursor")));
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
                        actor(r, a),
                        uuid(id),
                        createBody(b, platform(r), true),
                        version(b, "version"),
                        match(r),
                        key(r),
                        requestId(r),
                        intervention(b, platform(r))));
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
        fields(b, platform(r), "version", "confirmed");
        return response(
                r,
                service.deleteDraft(
                        actor(r, a),
                        uuid(id),
                        version(b, "version"),
                        match(r),
                        bool(b, "confirmed"),
                        key(r),
                        requestId(r),
                        intervention(b, platform(r))));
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
        fields(b, intervention, names.toArray(String[]::new));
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
}
