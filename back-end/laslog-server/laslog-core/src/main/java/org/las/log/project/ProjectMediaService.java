package org.las.log.project;

import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.MarkdownSummary;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectMediaDocuments.Budget;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceSource;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Project-owned documents and references. All changes serialize on the owning project row. */
public final class ProjectMediaService {
    public enum Purpose {
        DESCRIPTION,
        COVER
    }

    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record Projection(
            UUID projectId,
            String version,
            String ownerSetVersion,
            String description,
            String summary,
            UUID coverId,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
                    boolean referenceContent) {}

    public record Authority(UUID projectId, boolean canEditDescription, boolean canEditCover) {}

    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record Upload(UUID imageId, boolean available) {}

    public record StoredImage(
            UUID imageId,
            UUID storeId,
            long size,
            String sha256,
            String mediaType,
            boolean animated,
            Instant unreferencedAt) {}

    public record Read(
            UUID principal, StoredImage image, Instant deadline, TimeAuthority.Proof proof) {}

    private record Scope(UUID project, Purpose purpose) {
        Key key() {
            return Key.root(project, Kind.valueOf(purpose.name()));
        }
    }

    private record Caller(Facts facts, Instant deadline) {}

    private final ProjectMediaMapper media;
    private final ProjectMapper projects;
    private final ProjectMembershipMapper membership;
    private final ProjectAuthority authority;
    private final PlatformMutation platform;
    private final AuthorizationSubjects subjects;
    private final BrowserLoginAuthority login;
    private final TimeAuthority time;
    private final ProjectMediaDocuments documents;
    private final ReferenceDocuments references;

    public ProjectMediaService(
            ProjectMediaMapper media,
            ProjectMapper projects,
            ProjectMembershipMapper membership,
            ProjectAuthority authority,
            PlatformMutation platform,
            AuthorizationSubjects subjects,
            BrowserLoginAuthority login,
            TimeAuthority time,
            ProjectMediaDocuments documents,
            ReferenceDocuments references) {
        this.media = media;
        this.projects = projects;
        this.membership = membership;
        this.authority = authority;
        this.platform = platform;
        this.subjects = subjects;
        this.login = login;
        this.time = time;
        this.documents = documents;
        this.references = references;
    }

    public Projection read(EntryActor actor, UUID project) {
        return reading(
                actor,
                project,
                (caller, scope) -> {
                    var row = scope.access().project();
                    var article = media.article(project);
                    var cover = media.cover(project);
                    var markdown = article == null ? null : article.description();
                    boolean tracked = references.tracked(descriptionSource(project), markdown);
                    authority.recheckRead(caller.facts(), scope);
                    return new Projection(
                            project,
                            Long.toString(row.managementVersion()),
                            Long.toString(row.ownerSetVersion()),
                            ReferenceDocuments.neutralBody(markdown, tracked),
                            row.summary() != null
                                    ? row.summary()
                                    : article == null ? null : article.derivedSummary(),
                            cover,
                            tracked);
                });
    }

    public ProjectTaskQueries.ContentBody descriptionBody(
            EntryActor actor, UUID project, boolean author) {
        if (author)
            return writing(
                    actor,
                    caller -> {
                        var proof = edit(caller, new Scope(project, Purpose.DESCRIPTION));
                        var row = media.article(project);
                        authority.recheckMember(caller.facts(), proof);
                        return new ProjectTaskQueries.ContentBody(
                                Long.toString(proof.access().project().managementVersion()),
                                row == null ? null : row.description(),
                                null);
                    });
        return reading(
                actor,
                project,
                (caller, proof) -> {
                    var row = media.article(project);
                    var projection =
                            references.read(
                                    caller.facts(),
                                    descriptionSource(project),
                                    row == null ? null : row.description(),
                                    false);
                    authority.recheckRead(caller.facts(), proof);
                    return new ProjectTaskQueries.ContentBody(
                            Long.toString(proof.access().project().managementVersion()),
                            projection.markdown(),
                            projection.resources());
                });
    }

    public List<ReferenceProjection> qualifyDescription(
            EntryActor actor, UUID project, List<ReferenceKey> targets) {
        return writing(
                actor,
                caller -> {
                    var proof = edit(caller, new Scope(project, Purpose.DESCRIPTION));
                    var result = references.qualify(caller.facts(), targets);
                    authority.recheckMember(caller.facts(), proof);
                    return result;
                });
    }

    private static ReferenceSource descriptionSource(UUID project) {
        return new ReferenceSource(ReferenceSource.Field.PROJECT_DESCRIPTION, project, null);
    }

    public Authority editAuthority(EntryActor actor, UUID project) {
        return login.reviewable(
                actor,
                (ignored, deadline, qualified) ->
                        authorize(
                                actor,
                                deadline,
                                false,
                                caller -> {
                                    var scope = readable(caller, project, qualified);
                                    var access = scope.access();
                                    var mutable =
                                            access.member()
                                                    && access.project().lifecycle().equals("ACTIVE")
                                                    && !access.suspended()
                                                    && !access.project().deletionExecuting();
                                    boolean description = mutable && access.profileUpdate();
                                    boolean cover = mutable && scope.dailyManager();
                                    if (description || cover)
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    authority.recheckRead(caller.facts(), scope);
                                    return new Authority(project, description, cover);
                                }));
    }

    public ProjectMediaDocuments.Capacity capacity(
            EntryActor actor, UUID project, Purpose purpose) {
        var scope = new Scope(project, purpose);
        return writing(
                actor,
                caller -> {
                    var proof = edit(caller, scope);
                    var result = documents.capacity(scope.key(), Budget.DOCUMENT);
                    authority.recheckMember(caller.facts(), proof);
                    return result;
                });
    }

    public Upload uploaded(EntryActor actor, UUID project, Purpose purpose, UUID key) {
        var scope = new Scope(project, purpose);
        return writing(
                actor,
                caller -> {
                    var proof = edit(caller, scope);
                    var result =
                            documents.uploaded(scope.key(), caller.facts().id(), key, null, now());
                    authority.recheckMember(caller.facts(), proof);
                    return result;
                });
    }

    public Upload upload(
            EntryActor actor,
            UUID project,
            Purpose purpose,
            UUID key,
            long size,
            InputStream input) {
        var scope = new Scope(project, purpose);
        var plan =
                writing(
                        actor,
                        caller -> {
                            var proof = edit(caller, scope);
                            var prepared =
                                    documents.prepare(
                                            scope.key(),
                                            caller.facts().id(),
                                            key,
                                            size,
                                            Budget.DOCUMENT,
                                            null,
                                            now());
                            authority.recheckMember(caller.facts(), proof);
                            return prepared;
                        });
        return documents.stage(
                plan,
                input,
                commit ->
                        writing(
                                actor,
                                caller -> {
                                    var proof = edit(caller, scope);
                                    if (!plan.principal().equals(caller.facts().id())) missing();
                                    var result = commit.apply(now());
                                    authority.recheckMember(caller.facts(), proof);
                                    return result;
                                }));
    }

    public <T> T readImage(
            EntryActor actor, UUID project, Purpose purpose, UUID image, Function<Read, T> pin) {
        return reading(
                actor,
                project,
                (caller, checked) -> {
                    var visible = documents.published(new Scope(project, purpose).key(), image);
                    var until = checked.access().authorityUntil();
                    var deadline =
                            until != null && until.isBefore(caller.deadline())
                                    ? until
                                    : caller.deadline();
                    T result =
                            pin.apply(
                                    new Read(caller.facts().id(), visible, deadline, time.proof()));
                    authority.recheckRead(caller.facts(), checked);
                    return result;
                });
    }

    public ProjectMembershipService.Receipt describe(
            EntryActor actor,
            UUID project,
            String description,
            ProjectProfileService.Guard guard,
            String match,
            String key,
            String requestId) {
        String canonical = ServerText.text(description, 16000, false, true);
        var graph = ReferenceDocuments.prepare(canonical);
        String summary = MarkdownSummary.extract(graph.summarySource());
        var scope = new Scope(project, Purpose.DESCRIPTION);
        return change(
                actor,
                scope,
                canonical,
                guard,
                match,
                key,
                requestId,
                (caller, at) -> {
                    var prior = media.article(project);
                    documents.adopt(scope.key(), canonical, Budget.DOCUMENT, at);
                    require(media.saveArticle(project, canonical, summary));
                    if (!Objects.equals(prior == null ? null : prior.description(), canonical)) {
                        references.replace(
                                caller.facts(), descriptionSource(project), graph, false);
                    }
                });
    }

    public ProjectMembershipService.Receipt cover(
            EntryActor actor,
            UUID project,
            UUID image,
            ProjectProfileService.Guard guard,
            String match,
            String key,
            String requestId) {
        var scope = new Scope(project, Purpose.COVER);
        return change(
                actor,
                scope,
                image,
                guard,
                match,
                key,
                requestId,
                (caller, at) -> documents.adoptCover(scope.key(), image, at));
    }

    private ProjectMembershipService.Receipt change(
            EntryActor actor,
            Scope scope,
            Object value,
            ProjectProfileService.Guard guard,
            String match,
            String key,
            String requestId,
            java.util.function.BiConsumer<Caller, Instant> change) {
        if (guard == null
                || !guard.confirmed()
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var project = scope.project();
        String action =
                scope.purpose() == Purpose.DESCRIPTION
                        ? "PROJECT_DESCRIPTION_CHANGED"
                        : "PROJECT_COVER_CHANGED";
        String fingerprint =
                ProjectRoleFingerprint.governance(
                        project,
                        action,
                        project,
                        new ProjectRoleService.Guard(
                                guard.confirmed(),
                                Long.toString(guard.managementVersion()),
                                Long.toString(guard.ownerSetVersion())),
                        match,
                        Collections.singletonList(value));
        return writing(
                actor,
                caller -> {
                    UUID principal = caller.facts().id();
                    if (!membership.keyLock(principal, key)) unavailable();
                    var checked = edit(caller, scope);
                    var row = checked.access().project();
                    var prior = membership.key(principal, key);
                    if (prior != null) {
                        if (!now().isBefore(prior.expiresAt())
                                || !fingerprint.equals(prior.fingerprint()))
                            conflict(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        time.before(prior.expiresAt());
                        var accepted = membership.operation(prior.operationId(), principal);
                        if (accepted == null) missing();
                        time.before(accepted.retainUntil());
                        authority.recheckMember(caller.facts(), checked);
                        return receipt(accepted, true);
                    }
                    new ResourceVersion(row.managementVersion()).requireIfMatch(match);
                    if (row.ownerSetVersion() != guard.ownerSetVersion()
                            || row.managementVersion() != guard.managementVersion())
                        conflict(ApiErrorCode.PRECONDITION_FAILED);
                    Instant at = now(),
                            retain = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    change.accept(caller, at);
                    UUID event = BusinessIds.at(at);
                    require(
                            membership.change(
                                    event, project, principal, action, project, null, at, retain));
                    require(
                            platform.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            actor.issuer(),
                                            actor.subject(),
                                            action,
                                            project,
                                            "SUCCEEDED",
                                            "CHANGE_CONFIRMED",
                                            null,
                                            null,
                                            requestId,
                                            at,
                                            retain)));
                    authority.recheckMember(caller.facts(), checked);
                    require(media.revise(project, row.managementVersion(), now()));
                    var operation =
                            new ProjectMembershipMapper.Operation(
                                    BusinessIds.at(at),
                                    principal,
                                    project,
                                    project,
                                    action,
                                    "SUCCEEDED",
                                    row.managementVersion() + 1,
                                    row.ownerSetVersion(),
                                    at,
                                    retain);
                    require(membership.operationInsert(operation));
                    require(membership.recordOperationNotification(operation.operationId(), false));
                    require(
                            membership.keyInsert(
                                    principal, key, operation.operationId(), fingerprint, at));
                    return receipt(operation, false);
                });
    }

    public int expireBatch(int maximum) {
        return documents.expireBatch(maximum);
    }

    private ProjectAuthority.ScopeProof edit(Caller caller, Scope scope) {
        if (membership.lock(scope.project()) == null) missing();
        var checked = authority.requireMember(caller.facts(), scope.project());
        var access = checked.access();
        if (scope.purpose() == Purpose.COVER ? !checked.dailyManager() : !access.profileUpdate())
            missing();
        return checked;
    }

    private <T> T reading(
            EntryActor actor,
            UUID project,
            java.util.function.BiFunction<Caller, ProjectAuthority.ScopeProof, T> action) {
        return login.reviewable(
                actor,
                (ignored, deadline, qualified) ->
                        authorize(
                                actor,
                                deadline,
                                false,
                                caller ->
                                        action.apply(
                                                caller, readable(caller, project, qualified))));
    }

    private ProjectAuthority.ScopeProof readable(Caller caller, UUID project, boolean qualified) {
        var facts = caller.facts();
        if (facts.administrator()) {
            var ordinary = projects.access(project, facts.id(), facts.member(), false, now());
            if (ordinary == null || !ordinary.readable())
                BrowserLoginAuthority.requireQualification(qualified);
        }
        // This is the project document itself: project access already checks its visitor gate.
        return authority.requireRead(facts, project, true);
    }

    private <T> T writing(EntryActor actor, Function<Caller, T> action) {
        return login.qualified(
                actor, (ignored, deadline) -> authorize(actor, deadline, true, action));
    }

    private <T> T authorize(
            EntryActor actor, Instant deadline, boolean write, Function<Caller, T> action) {
        if (!(write ? platform.exclusiveGate() : platform.shareGate())) unavailable();
        var initial = subjects.own(actor.issuer(), actor.subject());
        if (initial == null || !initial.entered() || initial.terminal() || initial.suspended())
            missing();
        if (!subjects.shareProfiles(List.of(initial.id())).equals(List.of(initial.id()))) missing();
        var ready = subjects.ownWithReadiness(actor.issuer(), actor.subject());
        if (!initial.sameAuthorization(ready)) conflict(ApiErrorCode.STATE_CONFLICT);
        PeopleAdmission.requireCaller(Boolean.TRUE.equals(ready.ready()));
        T result = action.apply(new Caller(ready, deadline));
        if (!initial.sameAuthorization(subjects.own(actor.issuer(), actor.subject())))
            conflict(ApiErrorCode.STATE_CONFLICT);
        time.before(deadline);
        return result;
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ProjectMembershipService.Receipt receipt(
            ProjectMembershipMapper.Operation row, boolean repeated) {
        return new ProjectMembershipService.Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                "NOT_REQUIRED");
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void conflict(ApiErrorCode code) {
        throw new ApiException(code);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
