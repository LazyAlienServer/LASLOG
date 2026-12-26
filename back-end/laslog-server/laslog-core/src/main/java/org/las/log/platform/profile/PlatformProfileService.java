package org.las.log.platform.profile;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Profile presentation and narrow contact access. Identity and governance remain separately owned.
 */
public final class PlatformProfileService {
    public record View(
            UUID principalId,
            @JsonInclude(JsonInclude.Include.ALWAYS) String displayName,
            String bio,
            Instant enteredAt,
            Instant updatedAt,
            String revision,
            boolean hasAvatar,
            @JsonInclude(JsonInclude.Include.ALWAYS) String qq,
            boolean qqRequired,
            @JsonInclude(JsonInclude.Include.ALWAYS) String handle,
            @JsonInclude(JsonInclude.Include.ALWAYS) Instant handleChangeAvailableAt) {
        @Override
        public String toString() {
            return "OwnProfile[REDACTED]";
        }
    }

    public record Contact(String qq) {
        @Override
        public String toString() {
            return "MemberContact[REDACTED]";
        }
    }

    public record Initialization(
            boolean confirmed, Field<String> handle, Field<String> displayName, Field<String> qq) {
        @Override
        public String toString() {
            return "ProfileInitialization[REDACTED]";
        }
    }

    public record Field<T>(boolean supplied, T value) {}

    private record ProfileWrite(View view, boolean changed) {}

    private static final String READ = "profile.self.read",
            UPDATE = "profile.self.update",
            MANAGE = "platform.membership.manage";
    private static final Duration HANDLE_COOLDOWN = Duration.ofDays(30);
    private static final Pattern HANDLE = Pattern.compile("[A-Za-z0-9]+(?:[-_][A-Za-z0-9]+)*");
    private static final Set<String> RESERVED_HANDLES =
            Set.of("me", "admin", "system", "deleted", "unknown", "api", "las", "sso");
    private static final org.slf4j.Logger LOG =
            LoggerFactory.getLogger(PlatformProfileService.class);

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

    private static final String COMMUNITY_DIRECTORY = "people.directory.read",
            GOVERNANCE_DIRECTORY = "platform.people.directory.read";
    private static final String DIRECTORY_ORDER = "PRINCIPAL_ASC";
    private static final java.util.regex.Pattern PRINCIPAL_ID =
            java.util.regex.Pattern.compile("[0-9A-Fa-f]{8}-(?:[0-9A-Fa-f]{4}-){3}[0-9A-Fa-f]{12}");
    private final AvatarBudget avatarBudget;
    private final ProtectedCursor cursors;
    private final ProfileMapper mapper;
    private final ProfileActivity activity;
    private final EntryMapper entry;
    private final ApplicationEventPublisher events;
    private final BrowserLoginAuthority browser;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public PlatformProfileService(
            ProfileMapper mapper,
            ProfileActivity activity,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions,
            ApplicationEventPublisher events,
            AvatarBudget avatarBudget,
            ProtectedCursor cursors) {
        this.mapper = mapper;
        this.activity = activity;
        this.entry = entry;
        this.browser = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        this.events = events;
        this.avatarBudget = avatarBudget;
        this.cursors = cursors;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public View initialize(
            EntryActor actor, Initialization command, String ifMatch, String requestId) {
        if (!command.confirmed()) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var result =
                own(
                        actor,
                        UPDATE,
                        ignored -> {
                            var row = editable(actor, ifMatch);
                            var details =
                                    mapper.ownDetails(
                                            row.id()); // Read related rows after acquiring the
                            // profile lock.
                            String handle = details.handle();
                            if (command.handle().supplied()) {
                                String requested = canonicalHandle(command.handle().value());
                                if (handle != null && !handle.equals(requested))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                handle = requested;
                            }
                            String name =
                                    command.displayName().supplied()
                                            ? text(command.displayName().value(), 64, false)
                                            : row.displayName();
                            String qq =
                                    command.qq().supplied()
                                            ? QqNumber.checked(command.qq().value())
                                            : details.qq();
                            if (handle == null || (row.member() && qq == null))
                                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
                            boolean firstHandle = details.handle() == null;
                            boolean changedName = !Objects.equals(name, row.displayName());
                            boolean changedQq = !Objects.equals(qq, details.qq());
                            boolean wasReady =
                                    !firstHandle && (!row.member() || details.qq() != null);
                            if (!firstHandle && !changedName && !changedQq)
                                return new ProfileWrite(view(row, details), false);
                            // The only mutation on an already ready profile is adding a visitor's
                            // missing QQ.
                            if ((changedQq && details.qq() != null)
                                    || (wasReady && (row.member() || changedName)))
                                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                            if (firstHandle) claimHandle(actor, row.id(), handle);
                            if (changedQq) require(mapper.putContact(row.id(), qq));
                            Instant at = now();
                            require(
                                    mapper.updateInitialization(
                                            row.id(),
                                            row.revision(),
                                            name,
                                            changedName,
                                            firstHandle ? at : null,
                                            at));
                            audit(
                                    actor,
                                    row.id(),
                                    requestId,
                                    "PROFILE_INITIALIZE",
                                    "SUCCEEDED",
                                    wasReady ? "PROFILE_CONTACT_ADDED" : "PROFILE_INITIALIZED",
                                    at);
                            return new ProfileWrite(view(ownRow(actor, false)), true);
                        });
        return committed(actor, result);
    }

    public View changeHandle(
            EntryActor actor,
            String requested,
            boolean confirmed,
            String ifMatch,
            String requestId) {
        if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var result =
                own(
                        actor,
                        UPDATE,
                        ignored -> {
                            var row = editable(actor, ifMatch);
                            String handle = canonicalHandle(requested);
                            var details = mapper.ownDetails(row.id());
                            if (details.handle() == null)
                                throw new ApiException(
                                        ApiErrorCode.PROFILE_INITIALIZATION_REQUIRED);
                            if (details.handle().equals(handle))
                                return new ProfileWrite(view(row, details), false);
                            Instant available = row.handleChangedAt().plus(HANDLE_COOLDOWN);
                            requireHandleChangeAvailable(available);
                            require(mapper.deactivateCurrentHandle(row.id()));
                            claimHandle(actor, row.id(), handle);
                            Instant at = now();
                            if (at.isBefore(available))
                                throw new ApiException(ApiErrorCode.HANDLE_CHANGE_COOLDOWN);
                            require(mapper.updateHandleChange(row.id(), row.revision(), at));
                            audit(
                                    actor,
                                    row.id(),
                                    requestId,
                                    "PROFILE_HANDLE_CHANGE",
                                    "SUCCEEDED",
                                    "HANDLE_CHANGED",
                                    at);
                            TransactionSynchronizationManager.registerSynchronization(
                                    new TransactionSynchronization() {
                                        @Override
                                        public void beforeCommit(boolean readOnly) {
                                            requireHandleChangeAvailable(available);
                                        }
                                    });
                            return new ProfileWrite(view(ownRow(actor, false)), true);
                        });
        return committed(actor, result);
    }

    private void requireHandleChangeAvailable(Instant available) {
        if (now().isBefore(available)) throw new ApiException(ApiErrorCode.HANDLE_CHANGE_COOLDOWN);
    }

    private void claimHandle(EntryActor actor, UUID principalId, String handle) {
        int claimed = mapper.claimHandle(principalId, actor.issuer(), handle);
        if (claimed == 0) throw new ApiException(ApiErrorCode.HANDLE_UNAVAILABLE);
        require(claimed);
    }

    private static String canonicalHandle(String raw) {
        if (raw == null || raw.length() > 32)
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        String value = raw.toLowerCase(Locale.ROOT);
        if (RESERVED_HANDLES.contains(value))
            throw new ApiException(ApiErrorCode.HANDLE_UNAVAILABLE);
        if (raw.length() < 3 || !HANDLE.matcher(raw).matches())
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
    }

    private View committed(EntryActor actor, ProfileWrite write) {
        View profile = write.view();
        // own() returns only after the protected transaction commits and releases its locks.
        if (write.changed()
                && profile.handle() != null
                && (!profile.qqRequired() || profile.qq() != null)) {
            try {
                events.publishEvent(
                        new ProfileInitializationCommittedEvent(
                                actor, profile.principalId(), true));
            } catch (RuntimeException wakeFailed) {
                LOG.warn("Post-commit profile wake failed");
            }
        }
        return profile;
    }

    public View read(EntryActor actor) {
        return own(actor, READ, ignored -> view(ownRow(actor, false)));
    }

    public View update(
            EntryActor actor,
            String displayName,
            String bio,
            boolean confirmed,
            String ifMatch,
            String requestId) {
        try {
            if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            String name = text(displayName, 64, false);
            String about = text(bio, 500, true);
            var result =
                    own(
                            actor,
                            UPDATE,
                            ignored -> {
                                var row = editable(actor, ifMatch);
                                if (Objects.equals(row.displayName(), name)
                                        && Objects.equals(row.bio(), about))
                                    return new ProfileWrite(view(row), false);
                                Instant now = now();
                                require(mapper.update(row.id(), row.revision(), name, about, now));
                                audit(
                                        actor,
                                        row.id(),
                                        requestId,
                                        "PROFILE_SELF_UPDATE",
                                        "SUCCEEDED",
                                        "PROFILE_UPDATED",
                                        now);
                                return new ProfileWrite(view(ownRow(actor, false)), true);
                            });
            return committed(actor, result);
        } catch (ApiException denied) {
            failure(actor, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SecurityStateException ended) {
            failure(actor, requestId, "DENIED", "SESSION_EXPIRED");
            throw ended;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException unavailable) {
            failure(actor, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public View updateContact(
            EntryActor actor, String qq, boolean confirmed, String ifMatch, String requestId) {
        if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var result =
                own(
                        actor,
                        UPDATE,
                        ignored -> {
                            var row = editable(actor, ifMatch);
                            QqNumber.checked(qq);
                            if (row.member() && qq == null)
                                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
                            var details = mapper.ownDetails(row.id());
                            if (Objects.equals(details.qq(), qq))
                                return new ProfileWrite(view(row, details), false);
                            if (details.qq() == null)
                                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                            require(
                                    qq == null
                                            ? mapper.deleteContact(row.id())
                                            : mapper.putContact(row.id(), qq));
                            return new ProfileWrite(
                                    changed(actor, row, "PROFILE_CONTACT_UPDATED", requestId),
                                    true);
                        });
        return committed(actor, result);
    }

    View upload(
            EntryActor actor,
            InputStream input,
            int size,
            String ifMatch,
            String requestId,
            AvatarBudget.Lease lease) {
        if (size < 1) throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        if (size > ProfileAvatar.MAX_INPUT)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        avatarTransaction(
                actor,
                lease,
                UPDATE,
                ignored -> {
                    new ResourceVersion(ownRow(actor, false).revision()).requireIfMatch(ifMatch);
                    return null;
                });
        ProfileAvatar.Images images = ProfileAvatar.receive(input, size);
        return avatarTransaction(
                actor,
                lease,
                UPDATE,
                ignored -> {
                    var row = editable(actor, ifMatch);
                    require(mapper.putAvatarPair(row.id(), images.png(), images.thumb()));
                    return changed(actor, row, "PROFILE_AVATAR_REPLACED", requestId);
                });
    }

    View clearAvatar(
            EntryActor actor,
            boolean confirmed,
            String ifMatch,
            String requestId,
            AvatarBudget.Lease lease) {
        if (!confirmed) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return avatarTransaction(
                actor,
                lease,
                UPDATE,
                ignored -> {
                    var row = editable(actor, ifMatch);
                    if (mapper.deleteAvatar(row.id()) == 0) return view(row);
                    return changed(actor, row, "PROFILE_AVATAR_CLEARED", requestId);
                });
    }

    public byte[] ownAvatar(EntryActor actor, AvatarBudget.Lease lease, boolean thumbnail) {
        return avatarTransaction(
                actor,
                lease,
                READ,
                viewer -> {
                    if (thumbnail) avatarBudget.requireOpen();
                    var image = mapper.avatar(viewer.id(), thumbnail);
                    if (image == null) throw unavailable();
                    return image.png();
                });
    }

    public byte[] otherAvatar(
            EntryActor actor, Supplier<UUID> target, AvatarBudget.Lease lease, boolean thumbnail) {
        return avatarTransaction(
                actor,
                lease,
                COMMUNITY_DIRECTORY,
                viewer -> {
                    avatarBudget.requireOpen();
                    var image = mapper.communityAvatar(target.get(), issuer, thumbnail);
                    if (image == null) throw unavailable();
                    return image.png();
                });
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

    private <T> T avatarTransaction(
            EntryActor actor,
            AvatarBudget.Lease lease,
            String capability,
            Function<ProfileMapper.Target, T> work) {
        return lease.database(() -> own(actor, capability, work));
    }

    public Contact memberContact(
            EntryActor actor, UUID id, String reason, boolean confirmed, String requestId) {
        if (!confirmed
                || text(reason, 512, false) == null
                || reason.indexOf(0x2028) >= 0
                || reason.indexOf(0x2029) >= 0)
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return own(
                actor,
                MANAGE,
                viewer -> {
                    String qq = mapper.memberContact(issuer, id);
                    if (qq == null) throw unavailable();
                    // A justification is required, but only the fixed purpose enters audit
                    // evidence.
                    audit(
                            actor,
                            id,
                            requestId,
                            "MEMBER_CONTACT_READ",
                            "SUCCEEDED",
                            "MEMBER_CONTACT",
                            now());
                    return new Contact(qq);
                });
    }

    public List<MemberSearchHit> searchMembers(EntryActor actor, SearchTerms search, int limit) {
        SearchTerms.requireLimit(limit);
        return own(actor, COMMUNITY_DIRECTORY, viewer -> searchMembers(search, limit, 0));
    }

    public NumberedPage<MemberSearchHit> searchMembers(
            EntryActor actor, SearchTerms search, NumberedPageParameters page) {
        return own(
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
        return own(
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
        return own(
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
        return own(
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
            return browser.reviewable(
                    actor,
                    (login, deadline, qualified) ->
                            guarded(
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

    public void foregroundVisit(EntryActor actor) {
        own(
                actor,
                READ,
                viewer -> {
                    PeopleAdmission.requireCaller(mapper.callerReady(viewer.id()));
                    activity.visit(viewer.id(), now());
                    return null;
                });
    }

    public record Population(long members, long visitors) {}

    public Population governancePopulation(EntryActor actor) {
        return own(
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
        return own(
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
                            rows ->
                                    rows.stream()
                                            .map(PlatformProfileService::governancePerson)
                                            .toList());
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
        return own(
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
        String query = text(rawQuery, 64, false);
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

    private <T> T own(EntryActor actor, String capability, Function<ProfileMapper.Target, T> work) {
        try {
            boolean governance =
                    MANAGE.equals(capability) || GOVERNANCE_DIRECTORY.equals(capability);
            Supplier<T> operation = () -> guarded(actor, capability, governance, work);
            return governance
                    ? browser.qualified(actor, operation)
                    : browser.ordinary(actor, operation);
        } catch (org.springframework.dao.DataAccessException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private <T> T guarded(
            EntryActor actor,
            String capability,
            boolean governance,
            Function<ProfileMapper.Target, T> work) {
        Supplier<T> authorized =
                () -> {
                    if (!entry.shareGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var principal = entry.findPrincipal(actor.issuer(), actor.subject());
                    boolean requiresReady = governance || COMMUNITY_DIRECTORY.equals(capability);
                    var profile =
                            principal == null
                                    ? null
                                    : requiresReady
                                            ? mapper.shareCallerProfile(principal.id())
                                            : entry.profile(principal.id());
                    if (principal != null && mapper.suppressed(principal.id()))
                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                    PlatformAuthority.require(
                            capability,
                            principal,
                            profile,
                            governance
                                    && principal != null
                                    && entry.activeAdministrator(principal.id()));
                    // Read readiness in a fresh statement after locking the profile against edits.
                    if (requiresReady)
                        PeopleAdmission.requireCaller(mapper.callerReady(principal.id()));
                    return work.apply(
                            new ProfileMapper.Target(
                                    principal.id(),
                                    principal.issuer(),
                                    principal.subject(),
                                    profile.member()));
                };
        return MANAGE.equals(capability)
                ? passwords.withRecent(actor.login(), authorized)
                : authorized.get();
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private ProfileMapper.Row ownRow(EntryActor actor, boolean lock) {
        var row =
                lock
                        ? mapper.lockOwn(actor.issuer(), actor.subject())
                        : mapper.own(actor.issuer(), actor.subject());
        if (row == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return row;
    }

    private ProfileMapper.Row editable(EntryActor actor, String ifMatch) {
        var row = ownRow(actor, true);
        new ResourceVersion(row.revision()).requireIfMatch(ifMatch);
        if (row.revision() == Long.MAX_VALUE)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return row;
    }

    private View changed(EntryActor actor, ProfileMapper.Row row, String action, String requestId) {
        Instant now = now();
        require(mapper.touch(row.id(), row.revision(), now));
        audit(actor, row.id(), requestId, action, "SUCCEEDED", action, now);
        return view(ownRow(actor, false));
    }

    private View view(ProfileMapper.Row row) {
        return view(row, mapper.ownDetails(row.id()));
    }

    private static View view(ProfileMapper.Row row, ProfileMapper.OwnDetails details) {
        Instant available =
                row.handleChangedAt() == null ? null : row.handleChangedAt().plus(HANDLE_COOLDOWN);
        return new View(
                row.id(),
                row.displayName(),
                row.bio(),
                row.enteredAt(),
                row.updatedAt(),
                Long.toString(row.revision()),
                details.hasAvatar(),
                details.qq(),
                row.member(),
                details.handle(),
                available);
    }

    static String text(String value, int maximum, boolean multiline) {
        if (value == null) return null;
        // Bound processing before trimming, while allowing boundary whitespace around a valid
        // bounded field.
        if (value.length() > 4096) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i)))
                    throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            } else if (Character.isLowSurrogate(c))
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        if (multiline) value = value.replace("\r\n", "\n").replace('\r', '\n');
        if (value.codePoints()
                .anyMatch(cp -> Character.isISOControl(cp) && !(multiline && cp == '\n')))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        int first = 0, last = value.length();
        while (first < last) {
            int cp = value.codePointAt(first);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            first += Character.charCount(cp);
        }
        while (last > first) {
            int cp = value.codePointBefore(last);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            last -= Character.charCount(cp);
        }
        value = value.substring(first, last);
        if (value.codePointCount(0, value.length()) > maximum)
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value.isEmpty() ? null : value;
    }

    private void audit(
            EntryActor actor,
            UUID profile,
            String requestId,
            String action,
            String outcome,
            String reason,
            Instant time) {
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                BusinessIds.at(time),
                                actor.issuer(),
                                actor.subject(),
                                action,
                                profile,
                                outcome,
                                reason,
                                null,
                                null,
                                requestId,
                                time,
                                time.plusSeconds(90 * 86400L))));
    }

    private void failure(EntryActor actor, String requestId, String outcome, String reason) {
        try {
            auditTx.execute(
                    status -> {
                        audit(
                                actor,
                                null,
                                requestId,
                                "PROFILE_SELF_UPDATE",
                                outcome,
                                reason,
                                now());
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
