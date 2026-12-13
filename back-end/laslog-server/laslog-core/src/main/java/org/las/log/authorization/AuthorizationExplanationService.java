package org.las.log.authorization;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.visitor.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Current source/path explanation. Output is neither a permission token nor a complete command
 * preview.
 */
public final class AuthorizationExplanationService {
    public record CapabilityView(
            String key,
            String source,
            String scopeType,
            boolean visitorGrantable,
            boolean delegable,
            String path,
            boolean implemented,
            boolean ownerAvailable,
            List<String> requiredCapabilities,
            List<String> remainingChecks) {}

    public record Catalog(
            int protocolVersion, String catalogRevision, List<CapabilityView> capabilities) {}

    public record Explanation(
            int protocolVersion,
            String catalogRevision,
            String capability,
            String evaluatedPath,
            String decision,
            String reason,
            List<String> sources,
            String scopeType,
            UUID scopeId,
            List<AuthorizationDependency> dependencies,
            Instant recheckAt,
            List<String> remainingChecks) {}

    private final AuthorizationFactsMapper facts;
    private final EntryMapper entry;
    private final VisitorResourceRegistry resources;
    private final VisitorAssignmentService visitors;
    private final SsoAccessObservationService access;
    private final BrowserLoginAuthority login;
    private final String issuer;
    private final Clock clock;
    private final TransactionTemplate auditTx;
    private final DomainAuthorityRegistry domains;
    private boolean legacyRoutesAvailable;

    public void legacyRoutesAvailable(boolean available) {
        legacyRoutesAvailable = available;
    }

    private boolean platformConnectionsAvailable;

    public void platformConnectionsAvailable(boolean available) {
        platformConnectionsAvailable = available;
    }

    private boolean networkSourceAvailable;

    public void networkSourceAvailable(boolean available) {
        networkSourceAvailable = available;
    }

    public AuthorizationExplanationService(
            AuthorizationFactsMapper facts,
            EntryMapper entry,
            VisitorResourceRegistry resources,
            VisitorAssignmentService visitors,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions) {
        this(
                facts,
                entry,
                resources,
                visitors,
                access,
                sessions,
                issuer,
                clock,
                transactions,
                new DomainAuthorityRegistry(List.of()));
    }

    public AuthorizationExplanationService(
            AuthorizationFactsMapper facts,
            EntryMapper entry,
            VisitorResourceRegistry resources,
            VisitorAssignmentService visitors,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions,
            DomainAuthorityRegistry domains) {
        this.facts = facts;
        this.entry = entry;
        this.resources = resources;
        this.visitors = visitors;
        this.access = access;
        login = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.issuer = issuer;
        this.clock = clock;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.domains = domains;
    }

    public Catalog catalog(EntryActor actor) {
        return safe(
                () ->
                        browser(
                                actor,
                                null,
                                false,
                                null,
                                context ->
                                        new Catalog(
                                                CapabilityCatalog.PROTOCOL_VERSION,
                                                CapabilityCatalog.REVISION,
                                                CapabilityCatalog.definitions().stream()
                                                        .map(this::view)
                                                        .toList())));
    }

    private CapabilityView view(CapabilityCatalog.Definition definition) {
        return new CapabilityView(
                definition.key(),
                definition.source().name(),
                definition.scopeType().name(),
                definition.visitorGrantable(),
                definition.delegable(),
                definition.path().name(),
                definition.implemented(),
                available(definition),
                definition.requiredCapabilities(),
                definition.remainingChecks());
    }

    public Explanation own(EntryActor actor, AuthorizationRequest request, String requestId) {
        validate(request);
        return safe(
                () ->
                        browser(
                                actor,
                                null,
                                false,
                                null,
                                context ->
                                        evaluate(
                                                context,
                                                context.caller(),
                                                request,
                                                null,
                                                requestId)));
    }

    public Explanation other(
            EntryActor actor, UUID principal, AuthorizationRequest request, String requestId) {
        try {
            validate(request);
            browser(actor, null, true, null, context -> null);
            var target = facts.target(principal);
            if (target == null || !target.entered() || !issuer.equals(target.issuer()))
                throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            var observed = access.current(target.subject());
            return browser(
                    actor,
                    observed,
                    true,
                    principal,
                    context -> {
                        var current = facts.target(principal);
                        if (current == null
                                || !current.entered()
                                || !current.issuer().equals(target.issuer())
                                || !current.subject().equals(target.subject()))
                            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                        return evaluate(context, current, request, observed, requestId);
                    });
        } catch (ApiException denied) {
            failure(actor, principal, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (RuntimeException unavailable) {
            failure(
                    actor,
                    principal,
                    requestId,
                    "UNAVAILABLE",
                    unavailable instanceof SsoStateUnavailableException
                            ? "SSO_STATE_UNAVAILABLE"
                            : "AUTHORIZATION_STATE_UNAVAILABLE");
            if (unavailable instanceof SsoStateUnavailableException
                    || unavailable instanceof SecurityStateException) throw unavailable;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private record Context(EntryActor actor, Facts caller, Instant deadline) {}

    private <T> T browser(
            EntryActor actor,
            SsoAccessObservation target,
            boolean administrator,
            UUID otherProfile,
            Function<Context, T> work) {
        return login.qualifiedWith(
                actor,
                target,
                (session, evidence) -> {
                    if (!entry.shareGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var caller = facts.own(actor.issuer(), actor.subject());
                    requireCaller(caller, administrator);
                    var ids =
                            otherProfile == null || otherProfile.equals(caller.id())
                                    ? List.of(caller.id())
                                    : List.of(caller.id(), otherProfile);
                    facts.shareProfiles(ids);
                    caller =
                            administrator
                                    ? facts.ownWithReadiness(actor.issuer(), actor.subject())
                                    : facts.own(actor.issuer(), actor.subject());
                    requireCaller(caller, administrator);
                    if (administrator)
                        PeopleAdmission.requireCaller(Boolean.TRUE.equals(caller.ready()));
                    Instant deadline = min(session.idleExpiresAt(), session.absoluteExpiresAt());
                    for (var row : evidence) deadline = min(deadline, row.validUntil());
                    T result = work.apply(new Context(actor, caller, deadline));
                    if (!now().isBefore(deadline)) throw new SsoStateUnavailableException();
                    return result;
                });
    }

    private void requireCaller(Facts caller, boolean administrator) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (!PlatformAuthority.candidate(
                CapabilityCatalog.require(
                        administrator
                                ? "platform.authorization.explain"
                                : "authorization.self.explain"),
                true,
                false,
                false,
                caller.member(),
                caller.administrator())) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private Explanation evaluate(
            Context context,
            Facts subject,
            AuthorizationRequest request,
            SsoAccessObservation target,
            String requestId) {
        var definition = CapabilityCatalog.require(request.capability());
        var result = new Evaluation(subject, context.deadline(), facts.platformRevision());
        resolve(result, subject, request, target, definition);
        if (target != null)
            audit(
                    context.actor(),
                    subject.id(),
                    requestId,
                    "SUCCEEDED",
                    "CURRENT_AUTHORITY_INSPECTED");
        // The audit and the final owner recheck share the protected read transaction.
        if (result.visitor != null)
            visitors.recheckAuthorityProof(
                    subject.id(),
                    VisitorCapability.ScopeType.valueOf(request.resourceType()),
                    request.resourceId(),
                    definition.key(),
                    result.visitor);
        if (result.domain != null)
            domains.owner(definition.key()).recheck(subject, request, result.domain);
        if (!now().isBefore(result.deadline)) throw new SsoStateUnavailableException();
        return result.explanation(definition);
    }

    /** A single explanation under construction. Only a candidate carries proof to recheck. */
    private static final class Evaluation {
        private final List<AuthorizationDependency> dependencies = new ArrayList<>();
        private String decision = "DENIED";
        private String reason;
        private List<String> sources = List.of();
        private String scopeType;
        private UUID scopeId;
        private Instant deadline;
        private DomainAuthority.Proof domain;
        private VisitorAssignmentService.AuthorityProof visitor;

        Evaluation(Facts subject, Instant deadline, long platformRevision) {
            this.deadline = deadline;
            dependencies.add(
                    new AuthorizationDependency("PLATFORM", Long.toString(platformRevision)));
            dependencies.add(
                    new AuthorizationDependency("PROFILE", Long.toString(subject.revision())));
        }

        void unavailable(String reason) {
            this.decision = "UNAVAILABLE";
            this.reason = reason;
        }

        void candidate(String source, String scope, UUID id, Instant until) {
            decision = "CANDIDATE";
            reason = "AUTHORITY_PRESENT";
            sources = List.of(source);
            scopeType = scope;
            scopeId = id;
            deadline = min(deadline, until);
        }

        Explanation explanation(CapabilityCatalog.Definition definition) {
            return new Explanation(
                    CapabilityCatalog.PROTOCOL_VERSION,
                    CapabilityCatalog.REVISION,
                    definition.key(),
                    definition.path().name(),
                    decision,
                    reason,
                    sources,
                    scopeType,
                    scopeId,
                    List.copyOf(dependencies),
                    deadline,
                    definition.remainingChecks());
        }
    }

    private void resolve(
            Evaluation result,
            Facts subject,
            AuthorizationRequest request,
            SsoAccessObservation target,
            CapabilityCatalog.Definition definition) {
        if (subject.terminal()
                || subject.suspended()
                || (target != null
                        && target.state().decision() != SsoAccessState.Decision.ALLOWED)) {
            result.reason = "SUBJECT_RESTRICTED";
        } else if (!definition.implemented()) {
            result.unavailable("IMPLEMENTATION_UNAVAILABLE");
        } else if (!available(definition)) {
            result.unavailable("RESOURCE_DOMAIN_UNAVAILABLE");
        } else if (definition.path() == CapabilityCatalog.Path.SELF
                && request.resourceId() != null
                && !request.resourceId().equals(subject.id())) {
            result.reason = "OWNER_MISMATCH";
        } else if (DomainAuthorityRegistry.owned(definition.path())) {
            resolveDomain(result, subject, request, definition);
        } else if (definition.path() == CapabilityCatalog.Path.VISITOR) {
            resolveVisitor(result, subject, request, definition);
        } else if (!PlatformAuthority.candidate(
                definition,
                subject.entered(),
                subject.terminal(),
                subject.suspended(),
                subject.member(),
                subject.administrator())) {
            result.reason =
                    definition.path() == CapabilityCatalog.Path.PEOPLE_DIRECTORY
                            ? "MISSING_PLATFORM_MEMBERSHIP"
                            : "MISSING_PLATFORM_ADMINISTRATOR";
        } else if (directory(definition) && !directoryReady(subject)) {
            result.reason = "PROFILE_INITIALIZATION_REQUIRED";
        } else {
            UUID id = definition.scopeType() == CapabilityCatalog.Scope.SELF ? subject.id() : null;
            result.candidate(definition.source().name(), definition.scopeType().name(), id, null);
        }
    }

    private void resolveDomain(
            Evaluation result,
            Facts subject,
            AuthorizationRequest request,
            CapabilityCatalog.Definition definition) {
        var proof = domains.owner(definition.key()).resolve(subject, request);
        if (!proof.candidate()) {
            result.reason =
                    definition.path() == CapabilityCatalog.Path.SERVER_CREATE
                            ? "MISSING_PLATFORM_ADMINISTRATOR"
                            : "RESOURCE_ACCESS_NOT_ESTABLISHED";
            return;
        }
        if (!definition.scopeType().name().equals(proof.scopeType())
                || (resourceScoped(definition.scopeType())
                        && !Objects.equals(request.resourceId(), proof.scopeId()))
                || !validSource(definition, proof.source()))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        result.domain = proof;
        result.dependencies.addAll(proof.dependencies());
        result.candidate(proof.source(), proof.scopeType(), proof.scopeId(), proof.until());
    }

    private static boolean resourceScoped(CapabilityCatalog.Scope scope) {
        return scope == CapabilityCatalog.Scope.SERVER
                || scope == CapabilityCatalog.Scope.PROJECT
                || scope == CapabilityCatalog.Scope.WORK;
    }

    private static boolean validSource(CapabilityCatalog.Definition definition, String source) {
        if (source.equals(definition.source().name())) return true;
        return switch (definition.path()) {
            case SERVER_ADMIN,
                    PROJECT_ADMIN,
                    PROJECT_READ,
                    PROJECT_OWNER,
                    PROJECT_WORK,
                    WORK_OWNER ->
                    source.equals("SYSTEM_ROLE");
            case SERVER_APPLICATION -> source.equals("VISITOR_ASSIGNMENT");
            default -> false;
        };
    }

    private void resolveVisitor(
            Evaluation result,
            Facts subject,
            AuthorizationRequest request,
            CapabilityCatalog.Definition definition) {
        VisitorAssignmentService.AuthorityProof proof;
        try {
            proof =
                    visitors.authorityProof(
                            subject.id(),
                            VisitorCapability.ScopeType.valueOf(request.resourceType()),
                            request.resourceId(),
                            definition.key());
        } catch (ApiException unavailable) {
            if (unavailable.code() == ApiErrorCode.RESOURCE_NOT_FOUND)
                result.reason = "RESOURCE_ACCESS_NOT_ESTABLISHED";
            else if (unavailable.code() == ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE)
                result.unavailable("RESOURCE_DOMAIN_UNAVAILABLE");
            else throw unavailable;
            return;
        }
        if (!proof.candidate()) {
            result.reason = "RESOURCE_ACCESS_NOT_ESTABLISHED";
            return;
        }
        result.visitor = proof;
        var resource = proof.resource();
        result.dependencies.add(new AuthorizationDependency("RESOURCE", resource.revision()));
        result.dependencies.add(new AuthorizationDependency("SCOPE", resource.scope().revision()));
        if (proof.readable() != null) {
            result.dependencies.add(
                    new AuthorizationDependency("SUPPORT_RESOURCE", proof.readable().revision()));
            result.dependencies.add(
                    new AuthorizationDependency(
                            "SUPPORT_SCOPE", proof.readable().scope().revision()));
        }
        result.candidate(
                definition.source().name(),
                resource.scope().type().name(),
                resource.scope().id(),
                proof.supportUntil());
    }

    private static boolean directory(CapabilityCatalog.Definition definition) {
        return definition.path() == CapabilityCatalog.Path.PEOPLE_DIRECTORY
                || definition.key().equals("platform.people.directory.read");
    }

    private boolean directoryReady(Facts subject) {
        var current = facts.ownWithReadiness(subject.issuer(), subject.subject());
        if (current == null || !current.sameAuthorization(subject) || current.ready() == null)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return current.ready();
    }

    private boolean available(CapabilityCatalog.Definition definition) {
        return definition.implemented()
                && (!definition.key().equals("minecraft.authentication_route.change")
                        || legacyRoutesAvailable)
                && (!definition.key().equals("platform.minecraft_connection.manage")
                        || platformConnectionsAvailable)
                && (!definition.key().equals("platform.minecraft_source.investigate")
                        || networkSourceAvailable)
                && (DomainAuthorityRegistry.owned(definition.path())
                        ? domains.available(definition.key())
                        : definition.path() != CapabilityCatalog.Path.VISITOR
                                || resources.available(VisitorCapability.from(definition.key())));
    }

    private static void validate(AuthorizationRequest request) {
        if (request == null || request.resourceType() == null) invalid();
        var definition = CapabilityCatalog.require(request.capability());
        if (definition.path() == CapabilityCatalog.Path.VISITOR) {
            if (request.resourceId() == null
                    || !Set.of("SERVER", "PROJECT", "WORK", "ANNOUNCEMENT", "POLL")
                            .contains(request.resourceType())) invalid();
        } else if (!definition.scopeType().name().equals(request.resourceType())
                || (definition.scopeType() == CapabilityCatalog.Scope.PLATFORM
                        && request.resourceId() != null)
                || (resourceScoped(definition.scopeType()) && request.resourceId() == null))
            invalid();
    }

    private void audit(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        Instant time = now();
        if (entry.audit(
                        new EntryMapper.Audit(
                                BusinessIds.at(time),
                                actor.issuer(),
                                actor.subject(),
                                "AUTHORIZATION_EXPLAIN_OTHER",
                                target,
                                outcome,
                                reason,
                                null,
                                null,
                                requestId,
                                time,
                                time.plusSeconds(90 * 86400L)))
                != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private void failure(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        try {
            auditTx.execute(
                    status -> {
                        audit(actor, target, requestId, outcome, reason);
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static Instant min(Instant a, Instant b) {
        return a == null ? b : b == null ? a : a.isBefore(b) ? a : b;
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static <T> T safe(java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException | SsoStateUnavailableException | SecurityStateException expected) {
            throw expected;
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
}
