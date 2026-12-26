package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.api.PageParameters;
import org.las.log.api.ResourceVersion;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectActivityMapper.Post;
import org.las.log.project.ProjectActivityMapper.Row;
import org.las.log.project.ProjectMediaDocuments.AttemptOwner;
import org.las.log.project.ProjectMediaDocuments.Budget;
import org.las.log.project.ProjectMediaDocuments.Capacity;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.project.ProjectMediaService.Read;
import org.las.log.project.ProjectMediaService.Upload;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Project-owned manual posts and the authorized, current project timeline. */
public final class ProjectActivityService {
    private static final ContentLikes.Kind POST = ContentLikes.Kind.PROJECT_POST;
    private static final ContentLikes.Kind WORK = ContentLikes.Kind.WORK;
    private static final Budget IMAGE_BUDGET = new Budget(9, 10_000_000L, 10_000_000L);

    public record Activity(
            UUID id,
            String type,
            Instant occurredAt,
            String author,
            String body,
            Instant editedAt,
            String etag,
            String title,
            String summary,
            UUID coverId,
            String event,
            UUID progressId,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                    UUID completionId,
            ContentLikes.State likes,
            List<UUID> imageIds,
            boolean canEdit,
            boolean canRemove,
            boolean canPin) {}

    public record Page(
            List<Activity> items,
            Activity pinned,
            boolean canPost,
            boolean readOnly,
            String nextCursor) {}

    public record PostReceipt(UUID postId) {}

    public record LikeNotice(UUID projectId, UUID postId, ContentLikes.NoticeSummary summary) {}

    private final ProjectTaskAccess browser;
    private final ProjectAuthority authority;
    private final ProjectMembershipMapper members;
    private final ProjectActivityMapper mapper;
    private final ContentLikes likes;
    private final ProtectedCursor cursors;
    private final PlatformJournal journal;
    private final ProjectActivityEvents events;
    private final ProjectMediaDocuments media;
    private final TimeAuthority time;

    ProjectActivityService(
            ProjectTaskAccess browser,
            ProjectAuthority authority,
            ProjectMembershipMapper members,
            ProjectActivityMapper mapper,
            ContentLikes likes,
            ProtectedCursor cursors,
            PlatformJournal journal,
            ProjectActivityEvents events,
            ProjectMediaDocuments media,
            TimeAuthority time) {
        this.browser = browser;
        this.authority = authority;
        this.members = members;
        this.mapper = mapper;
        this.likes = likes;
        this.cursors = cursors;
        this.journal = journal;
        this.events = events;
        this.media = media;
        this.time = time;
    }

    public Page list(EntryActor actor, UUID project, String filter, Integer limit, String cursor) {
        String category = filter == null ? "ALL" : filter;
        if (!Set.of("ALL", "POST", "WORK", "EVENT").contains(category)) invalid();
        var params = PageParameters.of(limit, cursor);
        return browser.runAudience(
                actor,
                false,
                c -> {
                    var scope = read(c, project);
                    boolean progressVisible = ProjectAuthority.baseRead(c.facts(), scope.access());
                    boolean workVisible =
                            progressVisible
                                    || scope.access().project().lifecycle().equals("ACTIVE");
                    UUID pin =
                            category.equals("ALL") || category.equals("POST")
                                    ? mapper.pinned(project)
                                    : null;
                    var login = actor.login();
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_ACTIVITY",
                                    c.id(),
                                    login.loginId(),
                                    login.processGeneration(),
                                    project.toString(),
                                    category + ":" + pin,
                                    "TIME_DESC",
                                    params.limit());
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var position = page.lastTime();
                    Instant after = position == null ? null : Instant.parse(position.substring(2));
                    int source = position == null ? 0 : position.charAt(0) - '0';
                    int window = params.limit() + 1;
                    var found =
                            !workVisible && category.equals("WORK")
                                    ? List.<Row>of()
                                    : mapper.timeline(
                                            project,
                                            category,
                                            workVisible,
                                            progressVisible,
                                            after,
                                            page.lastId(),
                                            source,
                                            pin,
                                            window);
                    var works = ids(found, 2);
                    if (!works.isEmpty()) {
                        if (mapper.shareWorks(works).size() != works.size()
                                || !found.equals(
                                        mapper.timeline(
                                                project,
                                                category,
                                                workVisible,
                                                progressVisible,
                                                after,
                                                page.lastId(),
                                                source,
                                                pin,
                                                window))) conflict();
                    }
                    String next = null;
                    if (found.size() > params.limit()) {
                        found = found.subList(0, params.limit());
                        var tail = found.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        tail.source() + ":" + tail.occurredAt(),
                                        tail.id());
                    }
                    boolean member = c.facts().member();
                    boolean allowed = member && mutable(scope);
                    var pinned =
                            cursor == null && pin != null ? mapper.postRow(project, pin) : null;
                    var posts = new ArrayList<>(ids(found, 1));
                    if (pinned != null) posts.add(pin);
                    var postLikes = likes.batch(POST, posts, c.id(), allowed, member);
                    var workLikes = likes.batch(WORK, ids(found, 2), c.id(), allowed, member);
                    var items = new ArrayList<Activity>(found.size());
                    for (var row : found) {
                        var state =
                                switch (row.source()) {
                                    case 1 ->
                                            ContentLikes.forTarget(
                                                    postLikes, row.id(), allowed, member);
                                    case 2 ->
                                            ContentLikes.forTarget(
                                                    workLikes, row.id(), allowed, member);
                                    default -> null;
                                };
                        items.add(activity(row, state, c, scope));
                    }
                    var pinnedItem =
                            pinned == null
                                    ? null
                                    : activity(
                                            pinned,
                                            ContentLikes.forTarget(postLikes, pin, allowed, member),
                                            c,
                                            scope);
                    authority.recheckRead(c.facts(), scope);
                    return new Page(
                            List.copyOf(items), pinnedItem, canPost(scope), !mutable(scope), next);
                });
    }

    public Activity post(EntryActor actor, UUID project, UUID post) {
        return browser.runAudience(
                actor,
                false,
                c -> {
                    var scope = read(c, project);
                    var row = mapper.postRow(project, post);
                    if (row == null) missing();
                    var state =
                            likes.state(
                                    POST,
                                    post,
                                    c.id(),
                                    c.facts().member() && mutable(scope),
                                    c.facts().member());
                    authority.recheckRead(c.facts(), scope);
                    return activity(row, state, c, scope);
                });
    }

    public PostReceipt create(
            EntryActor actor,
            UUID project,
            String text,
            List<UUID> images,
            UUID stagedPost,
            String key,
            String request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        String body = ServerText.text(text, 2000, true, true);
        String order = checkedImageOrder(images);
        if (stagedPost == null && !order.isEmpty()) invalid();
        String action = "PROJECT_POST_CREATED";
        String fingerprint =
                ProjectRoleFingerprint.digest(
                        stagedPost == null
                                ? List.of(action, project, body)
                                : List.of(action, project, body, stagedPost, order));
        return browser.run(
                actor,
                true,
                c -> {
                    if (!members.keyLock(c.id(), key)) unavailable();
                    var parent = members.lock(project);
                    if (parent == null) missing();
                    var scope = write(c, project);
                    var replay = members.key(c.id(), key);
                    if (replay != null) {
                        if (!fingerprint.equals(replay.fingerprint())
                                || !browser.now().isBefore(replay.expiresAt())) {
                            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        }
                        var prior = members.operation(replay.operationId(), c.id());
                        if (prior == null) unavailable();
                        browser.before(replay.expiresAt());
                        browser.before(prior.retainUntil());
                        authority.recheckMember(c.facts(), scope);
                        return new PostReceipt(prior.targetId());
                    }
                    Instant at = browser.now();
                    UUID post = stagedPost == null ? BusinessIds.at(at) : stagedPost;
                    var imageKey = mediaKey(project, post);
                    var imageAttempt = stagedPost == null ? null : attempt(c, project, parent);
                    if (imageAttempt != null) media.reserve(imageAttempt, post, at);
                    require(
                            mapper.insert(
                                    new Post(
                                            post, project, c.id(), body, at, null, 0, false,
                                            order)));
                    if (imageAttempt != null)
                        media.adopt(
                                imageKey,
                                imageAttempt,
                                mediaReferences(imageKey, order),
                                IMAGE_BUDGET,
                                at);
                    record(actor, project, post, c.id(), action, request, at);
                    var operation =
                            new ProjectMembershipMapper.Operation(
                                    BusinessIds.at(at),
                                    c.id(),
                                    project,
                                    post,
                                    action,
                                    "SUCCEEDED",
                                    parent.managementVersion(),
                                    parent.ownerSetVersion(),
                                    at,
                                    ProjectActivityEvents.retain(at));
                    require(members.operationInsert(operation));
                    require(members.recordOperationNotification(operation.operationId(), false));
                    require(
                            members.keyInsert(
                                    c.id(), key, operation.operationId(), fingerprint, at));
                    authority.recheckMember(c.facts(), scope);
                    return new PostReceipt(post);
                });
    }

    public void edit(
            EntryActor actor,
            UUID project,
            UUID post,
            String text,
            List<UUID> images,
            String match,
            String request) {
        String body = ServerText.text(text, 2000, true, true);
        String requestedOrder = images == null ? null : checkedImageOrder(images);
        mutate(
                actor,
                project,
                post,
                match,
                request,
                "PROJECT_POST_EDITED",
                (c, scope, row, at) -> {
                    String order = requestedOrder == null ? row.imageOrder() : requestedOrder;
                    boolean changed = !row.imageOrder().equals(order);
                    if (!changed && row.body().equals(body)) return false;
                    var imageKey = mediaKey(project, post);
                    media.adopt(imageKey, mediaReferences(imageKey, order), IMAGE_BUDGET, at);
                    require(mapper.edit(project, post, body, order, at));
                    return true;
                });
    }

    public void remove(EntryActor actor, UUID project, UUID post, String match, String request) {
        mutate(
                actor,
                project,
                post,
                match,
                request,
                "PROJECT_POST_REMOVED",
                (c, scope, row, at) -> {
                    media.release(mediaKey(project, post), at);
                    require(mapper.remove(project, post));
                    return true;
                });
    }

    public void pin(
            EntryActor actor,
            UUID project,
            UUID post,
            boolean pinned,
            String match,
            String request) {
        mutate(
                actor,
                project,
                post,
                match,
                request,
                pinned ? "PROJECT_POST_PINNED" : "PROJECT_POST_UNPINNED",
                (c, scope, row, at) -> {
                    if (row.pinned() == pinned) return false;
                    UUID old = pinned ? mapper.pinned(project) : null;
                    if (old != null) require(mapper.setPin(project, old, false));
                    require(mapper.setPin(project, post, pinned));
                    return true;
                });
    }

    private void mutate(
            EntryActor actor,
            UUID project,
            UUID post,
            String match,
            String request,
            String action,
            PostMutation mutation) {
        browser.run(
                actor,
                true,
                c -> {
                    if (members.lock(project) == null) missing();
                    var scope = write(c, project);
                    var row = requirePost(project, post);
                    // Do not disclose the expected version to a caller without an applicable
                    // operation.
                    boolean pin =
                            action.equals("PROJECT_POST_PINNED")
                                    || action.equals("PROJECT_POST_UNPINNED");
                    if (pin
                            ? !manager(scope)
                            : !row.author().equals(c.id())
                                    && !(action.equals("PROJECT_POST_REMOVED") && manager(scope)))
                        missing();
                    ResourceVersion.requireRepresentation(match, tag(row.id(), row.revision()));
                    Instant at = browser.now();
                    if (mutation.apply(c, scope, row, at)) {
                        UUID event = record(actor, project, post, c.id(), action, request, at);
                        if (action.equals("PROJECT_POST_PINNED"))
                            events.notify(actor, project, event, action, at);
                    }
                    authority.recheckMember(c.facts(), scope);
                    return null;
                });
    }

    @FunctionalInterface
    private interface PostMutation {
        boolean apply(Caller caller, ProjectAuthority.ScopeProof scope, Post post, Instant at);
    }

    public UUID reserveImages(EntryActor actor, UUID project) {
        return browser.run(
                actor,
                true,
                c -> {
                    var parent = members.lock(project);
                    if (parent == null) missing();
                    var scope = write(c, project);
                    var key = media.reserve(attempt(c, project, parent), null, browser.now());
                    authority.recheckMember(c.facts(), scope);
                    return key.document();
                });
    }

    public Upload uploadImage(
            EntryActor actor,
            UUID project,
            UUID post,
            boolean staged,
            String match,
            UUID upload,
            long size,
            InputStream input) {
        var key = mediaKey(project, post);
        if (!staged && match == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        var plan =
                withImageEditor(
                        actor,
                        key,
                        staged,
                        match,
                        (c, attempt) ->
                                media.prepare(
                                        key,
                                        c.id(),
                                        upload,
                                        size,
                                        IMAGE_BUDGET,
                                        attempt,
                                        browser.now()));
        return media.stage(
                plan,
                input,
                commit ->
                        withImageEditor(
                                actor,
                                key,
                                staged,
                                match,
                                (c, attempt) -> {
                                    if (!c.id().equals(plan.principal())
                                            || !Objects.equals(attempt, plan.attempt())) missing();
                                    return commit.apply(browser.now());
                                }));
    }

    public Upload uploadedImage(
            EntryActor actor, UUID project, UUID post, boolean staged, UUID upload) {
        var key = mediaKey(project, post);
        return withImageEditor(
                actor,
                key,
                staged,
                null,
                (c, attempt) -> media.uploaded(key, c.id(), upload, attempt, browser.now()));
    }

    public Capacity imageCapacity(EntryActor actor, UUID project, UUID post, boolean staged) {
        var key = mediaKey(project, post);
        return withImageEditor(
                actor, key, staged, null, (c, attempt) -> media.capacity(key, IMAGE_BUDGET));
    }

    private <T> T withImageEditor(
            EntryActor actor,
            Key key,
            boolean staged,
            String match,
            BiFunction<Caller, AttemptOwner, T> use) {
        return browser.run(
                actor,
                true,
                c -> {
                    var parent = members.lock(key.project());
                    if (parent == null) missing();
                    var scope = write(c, key.project());
                    AttemptOwner owner = null;
                    if (staged) {
                        owner = attempt(c, key.project(), parent);
                        media.reserve(owner, key.document(), browser.now());
                    } else {
                        var post = requirePost(key.project(), key.document());
                        if (!c.id().equals(post.author())) missing();
                        if (match != null)
                            ResourceVersion.requireRepresentation(
                                    match, tag(post.id(), post.revision()));
                    }
                    T result = use.apply(c, owner);
                    authority.recheckMember(c.facts(), scope);
                    return result;
                });
    }

    public <T> T readImage(
            EntryActor actor, UUID project, UUID post, UUID image, Function<Read, T> pin) {
        return browser.runAudience(
                actor,
                false,
                c -> {
                    var scope = read(c, project);
                    var key = mediaKey(project, post);
                    var row = requirePost(project, post);
                    if (!imageIds(row.imageOrder()).contains(image)) missing();
                    var current = media.published(key, image);
                    Instant until = scope.access().authorityUntil(), deadline = c.deadline();
                    if (until != null && until.isBefore(deadline)) deadline = until;
                    T result = pin.apply(new Read(c.id(), current, deadline, time.proof()));
                    authority.recheckRead(c.facts(), scope);
                    return result;
                });
    }

    static ProjectMediaDocuments.OwnerProbe imageOwner(ProjectActivityMapper posts) {
        return new ProjectMediaDocuments.OwnerProbe() {
            @Override
            public Kind kind() {
                return Kind.PROJECT_POST;
            }

            @Override
            public Budget budget() {
                return IMAGE_BUDGET;
            }

            @Override
            public void verifySources() {
                if (posts.hasMissingImageDocument())
                    throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
            }

            @Override
            public ProjectMediaDocuments.Content content(Key key) {
                var row = posts.find(key.project(), key.document());
                return new ProjectMediaDocuments.Content(
                        row != null, row == null ? null : mediaReferences(key, row.imageOrder()));
            }
        };
    }

    private static String checkedImageOrder(List<UUID> images) {
        if (images == null || images.isEmpty()) return "";
        if (images.size() > IMAGE_BUDGET.maxImages())
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        if (images.stream().anyMatch(Objects::isNull)
                || new HashSet<>(images).size() != images.size()) invalid();
        return images.stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    private static List<UUID> imageIds(String order) {
        return order == null || order.isEmpty()
                ? List.of()
                : Arrays.stream(order.split(",")).map(UUID::fromString).toList();
    }

    // V99's Markdown-oriented bridge accepts only these generated attachment references.
    // User text never enters it, and this representation is not stored or rendered.
    private static String mediaReferences(Key key, String order) {
        return imageIds(order).stream()
                .map(image -> "![](" + key.imagePath(image) + ")")
                .collect(Collectors.joining("\n\n"));
    }

    private static Key mediaKey(UUID project, UUID post) {
        return new Key(project, Kind.PROJECT_POST, post);
    }

    private static AttemptOwner attempt(Caller c, UUID project, ProjectMapper.Row parent) {
        return new AttemptOwner(
                project,
                Kind.PROJECT_POST,
                c.id(),
                project,
                parent.managementVersion() + ":" + parent.ownerSetVersion());
    }

    public ContentLikes.State like(
            EntryActor actor, UUID project, UUID post, boolean desired, String request) {
        return browser.runAudience(
                actor,
                true,
                c -> {
                    var scope = read(c, project);
                    requirePost(project, post);
                    if (!c.facts().member()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    if (!mutable(scope)) throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
                    Instant at = browser.now();
                    var result =
                            likes.desired(
                                    POST,
                                    post,
                                    actor,
                                    c.id(),
                                    desired,
                                    at,
                                    request,
                                    () ->
                                            mapper.postCreator(
                                                    project, post, actor.issuer(), browser.now()));
                    authority.recheckRead(c.facts(), scope);
                    return result;
                });
    }

    public ContentLikes.People people(
            EntryActor actor, UUID project, UUID post, Integer limit, String cursor) {
        var params = PageParameters.of(limit, cursor);
        return browser.runAudience(
                actor,
                false,
                c -> {
                    var scope = read(c, project);
                    requirePost(project, post);
                    if (!c.facts().member()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var login = actor.login();
                    var binding =
                            new ProtectedCursor.Context(
                                    "CONTENT_LIKERS",
                                    c.id(),
                                    login.loginId(),
                                    login.processGeneration(),
                                    project + "/" + post,
                                    POST.name(),
                                    "LIKED_DESC",
                                    params.limit());
                    var result = likes.people(POST, post, binding, params, cursors);
                    authority.recheckRead(c.facts(), scope);
                    return result;
                });
    }

    public LikeNotice notice(EntryActor actor, UUID event) {
        return browser.runAudience(
                actor,
                false,
                c -> {
                    var window = likes.window(event, c.id());
                    if (window == null || window.kind() != POST) missing();
                    UUID post = window.targetId();
                    UUID project = mapper.projectOf(post);
                    if (project == null) missing();
                    var scope = read(c, project);
                    requirePost(project, post);
                    if (!mapper.postCreator(project, post, actor.issuer(), browser.now())
                            .contains(c.id())) missing();
                    var result =
                            new LikeNotice(
                                    project,
                                    post,
                                    likes.noticeSummary(window, c.id(), c.facts().member()));
                    authority.recheckRead(c.facts(), scope);
                    return result;
                });
    }

    private ProjectAuthority.ScopeProof read(Caller c, UUID project) {
        var scope = authority.requireRead(c.facts(), project, true);
        if (scope.access().project().deletionExecuting() || mapper.suppressed(project)) missing();
        return scope;
    }

    private ProjectAuthority.ScopeProof write(Caller c, UUID project) {
        var scope = authority.requireMember(c.facts(), project);
        if (mapper.suppressed(project)) missing();
        return scope;
    }

    private Post requirePost(UUID project, UUID post) {
        var row = mapper.find(project, post);
        if (row == null) missing();
        return row;
    }

    private UUID record(
            EntryActor actor,
            UUID project,
            UUID post,
            UUID caller,
            String action,
            String request,
            Instant at) {
        UUID event = BusinessIds.at(at);
        var retain = ProjectActivityEvents.retain(at);
        require(members.change(event, project, caller, action, post, null, at, retain));
        require(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                action,
                                post,
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                request,
                                at,
                                retain)));
        return event;
    }

    private static List<UUID> ids(List<Row> rows, int source) {
        return rows.stream().filter(r -> r.source() == source).map(Row::id).toList();
    }

    private static Activity activity(
            Row row, ContentLikes.State state, Caller c, ProjectAuthority.ScopeProof scope) {
        boolean post = row.source() == 1;
        boolean edit = post && canPost(scope) && c.id().equals(row.author());
        boolean manage = post && mutable(scope) && manager(scope);
        return new Activity(
                row.id(),
                post ? "POST" : row.source() == 2 ? "WORK" : "EVENT",
                row.occurredAt(),
                row.authorName(),
                row.body(),
                row.editedAt(),
                post ? tag(row.id(), row.revision()) : null,
                row.title(),
                row.summary(),
                row.coverId(),
                row.event(),
                row.progressId(),
                row.completionId(),
                state,
                post ? imageIds(row.imageOrder()) : List.of(),
                edit,
                edit || manage,
                manage);
    }

    private static boolean canPost(ProjectAuthority.ScopeProof scope) {
        return scope.access().member() && mutable(scope);
    }

    private static boolean manager(ProjectAuthority.ScopeProof scope) {
        return scope.access().member()
                && (scope.access().owner() || scope.access().businessStatusManager());
    }

    private static boolean mutable(ProjectAuthority.ScopeProof scope) {
        return !scope.access().suspended() && scope.access().project().lifecycle().equals("ACTIVE");
    }

    private static String tag(UUID id, long revision) {
        return "\"post-" + id + "-" + revision + "\"";
    }
}
