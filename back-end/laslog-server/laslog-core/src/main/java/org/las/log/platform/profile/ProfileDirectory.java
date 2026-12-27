package org.las.log.platform.profile;

import static org.las.log.platform.profile.ProfileAccess.COMMUNITY_DIRECTORY;
import static org.las.log.platform.profile.ProfileAccess.GOVERNANCE_DIRECTORY;
import static org.las.log.platform.profile.ProfileAccess.HANDLE;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;

/** Community and governance profile projections, including target-locked composed reads. */
public final class ProfileDirectory {
    public record DirectoryPerson(
            UUID principalId,
            String handle,
            String displayName,
            String relationship,
            boolean administrator,
            boolean hasAvatar,
            @JsonInclude(JsonInclude.Include.NON_NULL) ProfileActivity.Summary activity) {}

    public record DirectoryListItem(
            UUID principalId,
            String handle,
            @JsonInclude(JsonInclude.Include.ALWAYS) String displayName,
            String relationship,
            boolean administrator,
            boolean hasAvatar,
            @JsonInclude(JsonInclude.Include.NON_NULL) ProfileActivity.Summary activity) {}

    public record GovernancePerson(
            UUID principalId,
            String handle,
            String displayName,
            String relationship,
            boolean administrator,
            boolean hasAvatar,
            boolean suspended,
            String initializationState) {}

    public record DirectoryPage<T>(List<T> items, String nextCursor) {}

    public record ManagedPerson(GovernancePerson person, boolean platformAppointment) {}

    public record MemberSearchHit(
            UUID principalId,
            String handle,
            String displayName,
            String defaultGameName,
            boolean hasAvatar,
            int rank) {}

    public record Detail(
            UUID principalId,
            String handle,
            String displayName,
            String bio,
            String relationship,
            boolean administrator,
            boolean hasAvatar,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                    String qq,
            @JsonInclude(JsonInclude.Include.NON_NULL) ProfileActivity.Summary activity,
            @JsonInclude(JsonInclude.Include.NON_EMPTY)
                    List<ProfileActivity.Account> minecraftAccounts) {
        @Override
        public String toString() {
            return "ProfileDetail[REDACTED]";
        }
    }

    private static final String DIRECTORY_ORDER = "PRINCIPAL_ASC";
    private static final java.util.regex.Pattern PRINCIPAL_ID =
            java.util.regex.Pattern.compile("[0-9A-Fa-f]{8}-(?:[0-9A-Fa-f]{4}-){3}[0-9A-Fa-f]{12}");
    private final ProfileAccess access;
    private final ProfileMapper mapper;
    private final ProfileActivity activity;
    private final EntryMapper entry;
    private final AvatarBudget avatarBudget;
    private final ProtectedCursor cursors;
    private final Clock clock;
    private final String issuer;

    public ProfileDirectory(
            ProfileAccess access,
            ProfileMapper mapper,
            ProfileActivity activity,
            EntryMapper entry,
            AvatarBudget avatarBudget,
            ProtectedCursor cursors,
            Clock clock,
            String issuer) {
        this.access = access;
        this.mapper = mapper;
        this.activity = activity;
        this.entry = entry;
        this.avatarBudget = avatarBudget;
        this.cursors = cursors;
        this.clock = clock;
        this.issuer = issuer;
    }

    public byte[] otherAvatar(
            EntryActor actor, Supplier<UUID> target, AvatarBudget.Lease lease, boolean thumbnail) {
        return lease.database(
                () ->
                        access.own(
                                actor,
                                COMMUNITY_DIRECTORY,
                                viewer -> {
                                    avatarBudget.requireOpen();
                                    var image =
                                            mapper.communityAvatar(target.get(), issuer, thumbnail);
                                    if (image == null) throw unavailable();
                                    return image.png();
                                }));
    }

    public byte[] managedThumbnail(EntryActor actor, String selector, AvatarBudget.Lease lease) {
        return lease.database(
                () ->
                        managedRead(
                                actor,
                                selector,
                                (caller, target) -> {
                                    avatarBudget.requireOpen();
                                    var image = mapper.avatar(target.principalId(), true);
                                    if (image == null) throw unavailable();
                                    return image.png();
                                }));
    }

    public List<MemberSearchHit> searchMembers(EntryActor actor, SearchTerms search, int limit) {
        SearchTerms.requireLimit(limit);
        return access.own(actor, COMMUNITY_DIRECTORY, viewer -> searchMembers(search, limit, 0));
    }

    public NumberedPage<MemberSearchHit> searchMembers(
            EntryActor actor, SearchTerms search, NumberedPageParameters page) {
        return access.own(
                actor,
                COMMUNITY_DIRECTORY,
                viewer -> {
                    var items = searchMembers(search, page.limit(), page.offset());
                    try {
                        return new NumberedPage<>(items, mapper.countMemberSearch(issuer, search));
                    } catch (org.springframework.dao.QueryTimeoutException failure) {
                        throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                    }
                });
    }

    private List<MemberSearchHit> searchMembers(SearchTerms search, int limit, long offset) {
        try {
            var rows = mapper.searchMembers(issuer, search, limit, offset);
            if (!rows.isEmpty()) {
                var ids = rows.stream().map(ProfileMapper.SearchRow::principalId).toList();
                if (mapper.communityNames(issuer, ids, false).size() != ids.size()
                        || !rows.equals(mapper.searchMembers(issuer, search, limit, offset)))
                    throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
            }
            // Thumbnail readiness only affects the optional avatar, not visibility of names.
            boolean thumbnailsAvailable = avatarBudget.isOpen();
            return rows.stream()
                    .map(
                            row ->
                                    new MemberSearchHit(
                                            row.principalId(),
                                            row.handle(),
                                            row.displayName(),
                                            row.defaultGameName(),
                                            thumbnailsAvailable && row.hasAvatar(),
                                            row.rank()))
                    .toList();
        } catch (org.springframework.dao.QueryTimeoutException failure) {
            throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
        }
    }

    public DirectoryPage<DirectoryPerson> directory(
            EntryActor actor, String query, String relationship, Integer limit, String token) {
        return access.own(
                actor,
                COMMUNITY_DIRECTORY,
                viewer -> {
                    avatarBudget.requireOpen();
                    return page(
                            actor,
                            viewer.id(),
                            COMMUNITY_DIRECTORY,
                            query,
                            relationship,
                            null,
                            null,
                            limit,
                            token,
                            mapper::community,
                            ProfileMapper.DirectoryRow::id,
                            rows -> {
                                var summaries =
                                        activity.summaries(
                                                rows.stream()
                                                        .map(ProfileMapper.DirectoryRow::id)
                                                        .toList(),
                                                now());
                                return rows.stream()
                                        .map(
                                                row ->
                                                        new DirectoryPerson(
                                                                row.id(),
                                                                row.handle(),
                                                                row.displayName(),
                                                                relationship(row.member()),
                                                                row.administrator(),
                                                                row.hasAvatar(),
                                                                summaries.get(row.id())))
                                        .toList();
                            });
                });
    }

    public NumberedPage<DirectoryListItem> numberedDirectory(
            EntryActor actor,
            String query,
            String relationship,
            String sort,
            NumberedPageParameters page) {
        return access.own(
                actor,
                COMMUNITY_DIRECTORY,
                viewer -> {
                    avatarBudget.requireOpen();
                    boolean byName =
                            switch (sort == null ? "HANDLE_ASC" : sort) {
                                case "HANDLE_ASC" -> false;
                                case "NAME_ASC" -> true;
                                default -> throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
                            };
                    var search = directorySearch(query, relationship);
                    var rows =
                            mapper.numberedCommunity(
                                    issuer,
                                    search.pattern(),
                                    search.handleOnly(),
                                    relationship,
                                    byName,
                                    page.limit(),
                                    page.offset());
                    var first = rows.getFirst();
                    if (first.id() == null) return new NumberedPage<>(List.of(), first.total());
                    var summaries =
                            activity.summaries(
                                    rows.stream()
                                            .filter(ProfileMapper.NumberedDirectoryRow::member)
                                            .map(ProfileMapper.NumberedDirectoryRow::id)
                                            .toList(),
                                    now());
                    var items =
                            rows.stream()
                                    .map(
                                            row ->
                                                    new DirectoryListItem(
                                                            row.id(),
                                                            row.handle(),
                                                            row.displayName(),
                                                            relationship(row.member()),
                                                            row.administrator(),
                                                            row.hasAvatar(),
                                                            summaries.get(row.id())))
                                    .toList();
                    return new NumberedPage<>(items, first.total());
                });
    }

    public Detail communityDetail(EntryActor actor, String selector) {
        return access.own(
                actor,
                COMMUNITY_DIRECTORY,
                viewer -> {
                    avatarBudget.requireOpen();
                    UUID id = null;
                    String handle = null;
                    if (selector.startsWith("@")) {
                        var value = selector.substring(1);
                        if (value.length() < 3
                                || value.length() > 32
                                || !HANDLE.matcher(value).matches()) throw unavailable();
                        handle = value.toLowerCase(Locale.ROOT);
                    } else id = principalId(selector, ApiErrorCode.RESOURCE_NOT_FOUND);
                    var row = mapper.communityDetail(issuer, id, handle);
                    if (row == null) throw unavailable();
                    var checkedAt = now();
                    return new Detail(
                            row.id(),
                            row.handle(),
                            row.displayName(),
                            row.bio(),
                            relationship(row.member()),
                            row.administrator(),
                            row.hasAvatar(),
                            row.qq(),
                            activity.summaries(List.of(row.id()), checkedAt).get(row.id()),
                            activity.accounts(row.id(), checkedAt));
                });
    }

    /**
     * Canonical admitted viewer/target held for composed profile content reads, not a content
     * grant.
     */
    public static final class CommunityScope {
        private final EntryActor actor;
        private final UUID viewer;
        private final UUID person;
        private final boolean platformReviewer;

        private CommunityScope(
                EntryActor actor, UUID viewer, UUID person, boolean platformReviewer) {
            this.actor = actor;
            this.viewer = viewer;
            this.person = person;
            this.platformReviewer = platformReviewer;
        }

        public EntryActor actor() {
            return actor;
        }

        public UUID viewer() {
            return viewer;
        }

        public UUID person() {
            return person;
        }

        public boolean platformReviewer() {
            return platformReviewer;
        }
    }

    public <T> T withCommunityScope(
            EntryActor actor, UUID person, Function<CommunityScope, T> projection) {
        try {
            return access.reviewable(
                    actor,
                    (login, deadline, qualified) ->
                            access.guarded(
                                    actor,
                                    COMMUNITY_DIRECTORY,
                                    false,
                                    viewer -> {
                                        var target = mapper.shareCommunityTarget(issuer, person);
                                        if (target == null || !person.equals(target))
                                            throw unavailable();
                                        boolean platformReviewer =
                                                entry.activeAdministrator(viewer.id());
                                        if (platformReviewer)
                                            BrowserLoginAuthority.requireQualification(qualified);
                                        T result =
                                                projection.apply(
                                                        new CommunityScope(
                                                                actor,
                                                                viewer.id(),
                                                                person,
                                                                platformReviewer));
                                        if (!person.equals(
                                                mapper.shareCommunityTarget(issuer, person)))
                                            throw unavailable();
                                        PeopleAdmission.requireCaller(
                                                mapper.callerReady(viewer.id()));
                                        if (entry.activeAdministrator(viewer.id())
                                                != platformReviewer)
                                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                        return result;
                                    }));
        } catch (org.springframework.dao.DataAccessException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public record Population(long members, long visitors) {}

    public Population governancePopulation(EntryActor actor) {
        return access.own(
                actor,
                GOVERNANCE_DIRECTORY,
                viewer -> {
                    var counts = mapper.governancePopulation(viewer.issuer());
                    return new Population(counts.members(), counts.visitors());
                });
    }

    public DirectoryPage<GovernancePerson> governanceDirectory(
            EntryActor actor,
            String query,
            String state,
            String relationship,
            String exactId,
            Integer limit,
            String token) {
        return access.own(
                actor,
                GOVERNANCE_DIRECTORY,
                viewer -> {
                    if (state != null
                            && !state.equals("NORMAL")
                            && !state.equals("SUSPENDED")
                            && !state.equals("PENDING_INITIALIZATION"))
                        throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
                    UUID id =
                            exactId == null
                                    ? null
                                    : principalId(exactId, ApiErrorCode.VALIDATION_FAILED);
                    return page(
                            actor,
                            viewer.id(),
                            GOVERNANCE_DIRECTORY,
                            query,
                            relationship,
                            state,
                            id,
                            limit,
                            token,
                            mapper::governance,
                            ProfileMapper.GovernanceRow::id,
                            rows -> rows.stream().map(ProfileDirectory::governancePerson).toList());
                });
    }

    public ManagedPerson managedPerson(EntryActor actor, String selector) {
        return managedRead(
                actor,
                selector,
                (caller, target) ->
                        new ManagedPerson(target, entry.activeAdministrator(target.principalId())));
    }

    /**
     * Owner read callbacks use the exact target while the original qualified platform gate is held.
     */
    public <T> T managedRead(
            EntryActor actor, String selector, BiFunction<UUID, GovernancePerson, T> read) {
        return access.own(
                actor,
                GOVERNANCE_DIRECTORY,
                viewer -> {
                    UUID id =
                            "me".equals(selector)
                                    ? viewer.id()
                                    : principalId(selector, ApiErrorCode.RESOURCE_NOT_FOUND);
                    var rows =
                            mapper.governance(
                                    new ProfileMapper.DirectoryFilter(
                                            issuer, null, false, null, null, id, null, 1));
                    if (rows.isEmpty()) throw unavailable();
                    return read.apply(viewer.id(), governancePerson(rows.getFirst()));
                });
    }

    private static GovernancePerson governancePerson(ProfileMapper.GovernanceRow row) {
        return new GovernancePerson(
                row.id(),
                row.handle(),
                row.displayName(),
                relationship(row.member()),
                row.administrator(),
                row.hasAvatar(),
                row.suspended(),
                row.ready() ? "READY" : "PENDING_INITIALIZATION");
    }

    private <R, T> DirectoryPage<T> page(
            EntryActor actor,
            UUID caller,
            String scope,
            String rawQuery,
            String relationship,
            String state,
            UUID exactId,
            Integer requested,
            String token,
            Function<ProfileMapper.DirectoryFilter, List<R>> select,
            Function<R, UUID> id,
            Function<List<R>, List<T>> project) {
        int limit = PageParameters.of(requested, token).limit();
        var search = directorySearch(rawQuery, relationship);
        var query = search.query();
        // Length-prefix the free text; all other filter fields are validated enums or a UUID.
        String filter =
                relationship
                        + "|"
                        + state
                        + "|"
                        + exactId
                        + "|"
                        + (query == null ? "0:" : query.length() + ":" + query);
        var context =
                new ProtectedCursor.Context(
                        "PEOPLE_DIRECTORY",
                        caller,
                        actor.login().loginId(),
                        actor.login().processGeneration(),
                        scope,
                        filter,
                        DIRECTORY_ORDER,
                        limit);
        var cursor = token == null ? cursors.first(context) : cursors.read(context, token);
        var rows =
                select.apply(
                        new ProfileMapper.DirectoryFilter(
                                issuer,
                                search.pattern(),
                                search.handleOnly(),
                                relationship,
                                state,
                                exactId,
                                cursor.lastId(),
                                limit + 1));
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            next = cursors.next(context, cursor, DIRECTORY_ORDER, id.apply(rows.getLast()));
        }
        return new DirectoryPage<>(project.apply(rows), next);
    }

    private record DirectorySearch(String query, String pattern, boolean handleOnly) {}

    private static DirectorySearch directorySearch(String rawQuery, String relationship) {
        if (relationship != null
                && !relationship.equals("MEMBER")
                && !relationship.equals("VISITOR"))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        if (rawQuery != null
                && (rawQuery.length() > 128 || rawQuery.codePointCount(0, rawQuery.length()) > 64))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        String query = ProfileText.normalize(rawQuery, 64, false);
        if (query != null) query = query.toLowerCase(Locale.ROOT);
        boolean handleOnly = query != null && query.startsWith("@");
        String prefix = handleOnly ? query.substring(1) : query;
        String pattern =
                prefix == null
                        ? null
                        : prefix.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return new DirectorySearch(query, pattern, handleOnly);
    }

    private static String relationship(boolean member) {
        return member ? "MEMBER" : "VISITOR";
    }

    private static UUID principalId(String value, ApiErrorCode rejected) {
        if (!PRINCIPAL_ID.matcher(value).matches()) throw new ApiException(rejected);
        return UUID.fromString(value);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }
}
