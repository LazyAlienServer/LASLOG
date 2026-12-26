package org.las.log.work;

import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.entry.EntryActor;

/** Work owner's eligibility checks for its single like target. */
public final class WorkInteractions {
    private static final ContentLikes.Kind KIND = ContentLikes.Kind.WORK;

    public record LikeNotice(UUID workId, ContentLikes.NoticeSummary summary) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkLikeAccessMapper recipients;
    private final ContentLikes likes;
    private final WorkCommands commands;
    private final ProtectedCursor cursors;

    public WorkInteractions(
            ContentAccess access,
            WorkAuthority authority,
            WorkLikeAccessMapper recipients,
            ContentLikes likes,
            WorkCommands commands,
            ProtectedCursor cursors) {
        this.access = access;
        this.authority = authority;
        this.recipients = recipients;
        this.likes = likes;
        this.commands = commands;
        this.cursors = cursors;
    }

    public ContentLikes.State desired(EntryActor actor, UUID id, boolean desired, String request) {
        return access.withCaller(
                actor,
                java.util.List.of(),
                c -> {
                    var scope = resource(c, id);
                    ContentAccess.member(c);
                    if (scope.frozen()) throw new ApiException(ApiErrorCode.WORK_READ_ONLY);
                    var result =
                            likes.desired(
                                    KIND,
                                    id,
                                    actor,
                                    c.caller().id(),
                                    desired,
                                    commands.now(),
                                    request,
                                    () -> recipients.creators(id, actor.issuer(), commands.now()));
                    if (!scope.equals(resource(c, id))) conflict();
                    return result;
                });
    }

    public ContentLikes.People people(EntryActor actor, UUID id, Integer limit, String cursor) {
        var params = PageParameters.of(limit, cursor);
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = resource(c, id);
                    ContentAccess.member(c);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "CONTENT_LIKERS",
                                    id.toString(),
                                    KIND.name(),
                                    "LIKED_DESC",
                                    params.limit());
                    var result = likes.people(KIND, id, binding, params, cursors);
                    if (!scope.equals(resource(c, id))) conflict();
                    return result;
                });
    }

    public LikeNotice notice(EntryActor actor, UUID event) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var window = likes.window(event, c.caller().id());
                    if (window == null || window.kind() != KIND)
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    UUID id = window.targetId();
                    var scope = resource(c, id);
                    if (!recipients
                            .creators(id, actor.issuer(), commands.now())
                            .contains(c.caller().id())) {
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    }
                    var result =
                            new LikeNotice(
                                    id,
                                    likes.noticeSummary(
                                            window, c.caller().id(), c.caller().member()));
                    if (!scope.equals(resource(c, id))) conflict();
                    return result;
                });
    }

    private WorkMapper.Access resource(ContentAccess.Context c, UUID id) {
        var scope = authority.read(c.caller(), id);
        if (!visible(scope) || recipients.suppressed(id))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return scope;
    }

    static boolean visible(WorkMapper.Access scope) {
        return !scope.deleting() && !scope.work().state().equals("DRAFT");
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
