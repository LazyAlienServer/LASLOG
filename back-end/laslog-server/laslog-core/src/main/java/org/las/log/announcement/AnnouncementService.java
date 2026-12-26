package org.las.log.announcement;

import static org.las.log.announcement.AnnouncementAuthority.scopeId;
import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.api.text.MarkdownSummary;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.ContentAccess;
import org.las.log.bulletin.BulletinQuery;
import org.las.log.bulletin.BulletinText;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceSource;

/**
 * The caller's current short transaction is owned by ContentAccess, not an old operation receipt.
 */
public final class AnnouncementService {
    public record Create(
            String scopeKind,
            UUID scopeId,
            String title,
            String body,
            String priority,
            boolean requiresAck,
            boolean visitorAdmission,
            Instant expiresAt,
            boolean confirmed) {}

    public record Change(
            long version,
            String action,
            String title,
            String body,
            String priority,
            boolean requiresAck,
            boolean visitorAdmission,
            Instant expiresAt,
            String explanation,
            boolean notifyAudience,
            UUID revisionId,
            boolean confirmed,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> notifyMentions) {}

    public record Receipt(
            UUID operationId,
            UUID announcementId,
            String action,
            UUID targetId,
            String outcome,
            String version,
            Instant acceptedAt,
            boolean repeated) {}

    public record Detail(
            UUID announcementId,
            String scopeKind,
            UUID scopeId,
            String state,
            String priority,
            boolean requiresAck,
            boolean visitorAdmission,
            Instant expiresAt,
            Integer pinPosition,
            String version,
            UUID revisionId,
            String title,
            String body,
            Instant updatedAt,
            Instant withdrawnAt,
            String withdrawalExplanation,
            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean referenceContent) {}

    public record PublishedCard(
            UUID announcementId, String title, String priority, Instant updatedAt) {}

    public record Body(
            String version,
            UUID revisionId,
            String markdown,
            List<ReferenceProjection> resources) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private final ContentAccess access;
    private final AnnouncementAuthority authority;
    private final AnnouncementMapper mapper;
    private final AnnouncementDetails details;
    private final PlatformJournal journal;
    private final BulletinText text;
    private final ProtectedCursor cursors;
    private final AuthorizationSubjects facts;
    private final org.las.log.time.TimeAuthority time;
    private final AnnouncementFileMapper files;
    private final org.las.log.identity.session.PasswordEvidenceCustody passwords;
    private final org.las.log.project.ProjectContentAccess projects;
    private final ContentCommandAudit commandAudit;
    private final ReferenceDocuments references;
    private final ReferenceMentions mentions;
    private final ReferenceMentions.PublicationAudience referenceReaders;

    public AnnouncementService(
            ContentAccess access,
            AnnouncementAuthority authority,
            AnnouncementMapper mapper,
            PlatformJournal journal,
            BulletinText text,
            ProtectedCursor cursors,
            AuthorizationSubjects facts,
            org.las.log.time.TimeAuthority time,
            AnnouncementFileMapper files,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.project.ProjectContentAccess projects,
            ContentCommandAudit commandAudit,
            ReferenceDocuments references,
            ReferenceMentions mentions,
            ReferenceMentions.PublicationAudience referenceReaders) {
        this.access = access;
        this.authority = authority;
        this.mapper = mapper;
        this.references = references;
        this.mentions = mentions;
        this.referenceReaders = referenceReaders;
        this.details = new AnnouncementDetails(mapper, authority);
        this.journal = journal;
        this.text = text;
        this.cursors = cursors;
        this.facts = facts;
        this.time = time;
        this.files = files;
        this.passwords = passwords;
        this.projects = projects;
        this.commandAudit = commandAudit;
    }

    /** Publish-only reader. A manager's private drafts must not fill a preview window. */
    public List<PublishedCard> publishedCards(EntryActor actor) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var candidates =
                            mapper.publishedCardCandidates(
                                    "PLATFORM",
                                    null,
                                    c.caller().member(),
                                    now(),
                                    VisibleWindow.SCAN_LIMIT);
                    var rows =
                            readablePublished(
                                    c.caller(),
                                    candidates,
                                    AnnouncementMapper.PublishedCandidate::expiresAt,
                                    5);
                    if (rows.isEmpty()) return List.of();

                    // The same version-bound title as the detail. Both title sources require
                    // non-null title and body; no document body or reference is needed here.
                    var titles = new HashMap<UUID, String>();
                    for (var title : mapper.publishedCardTitles(rows))
                        titles.put(title.announcementId(), title.title());
                    var cards = new ArrayList<PublishedCard>(rows.size());
                    for (var row : rows) {
                        boolean unexpired = authority.unexpired(row.expiresAt());
                        var title = titles.get(row.announcementId());
                        if (title == null) unavailable();
                        if (unexpired)
                            cards.add(
                                    new PublishedCard(
                                            row.announcementId(),
                                            title,
                                            row.priority(),
                                            row.updatedAt()));
                    }
                    return List.copyOf(cards);
                });
    }

    public Page<Detail> serverOverview(EntryActor actor, UUID server) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var candidates =
                            mapper.publishedPreview(
                                    "SERVER",
                                    server,
                                    c.caller().member(),
                                    now(),
                                    VisibleWindow.SCAN_LIMIT);
                    var rows =
                            readablePublished(
                                    c.caller(), candidates, AnnouncementMapper.Row::expiresAt, 3);
                    return new Page<>(details.page(rows), null);
                });
    }

    private <T extends AnnouncementMapper.Audience> List<T> readablePublished(
            AuthorizationSubjects.Facts caller,
            List<T> candidates,
            Function<T, Instant> expiry,
            int limit) {
        var rows = new ArrayList<T>(limit);
        for (var row : candidates) {
            var expiresAt = expiry.apply(row);
            if (!authority.audience(caller, row) || !authority.unexpired(expiresAt)) continue;
            if (expiresAt != null) time.before(expiresAt);
            rows.add(row);
            if (rows.size() == limit) break;
        }
        return rows;
    }

    public Detail detail(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor, true, c -> details.view(authority.read(c.caller(), id)));
    }

    public List<ReferenceProjection> referenceTargets(
            EntryActor actor, UUID id, List<ReferenceKey> targets) {
        return access.withCaller(
                actor,
                List.of(),
                caller -> {
                    var source = authority.manage(caller.caller(), id, false, null);
                    if (!Set.of("DRAFT", "PUBLISHED").contains(authority.effectiveState(source)))
                        conflict();
                    return references.qualify(caller.caller(), targets);
                });
    }

    public List<ReferenceProjection> publicationMentions(EntryActor actor, UUID id, long expected) {
        return access.withCaller(
                actor,
                List.of(),
                caller -> {
                    var current = authority.manage(caller.caller(), id, true, null);
                    if (current.version() != expected)
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    var draft = mapper.draft(id);
                    if (!Set.of("DRAFT", "PUBLISHED").contains(authority.effectiveState(current))
                            || draft == null
                            || !Objects.equals(draft.baseRevision(), current.currentRevision()))
                        conflict();
                    return mentions.candidates(
                            caller.caller(),
                            referenceSource(id, null),
                            draft.body(),
                            mentionAudience(caller, id));
                });
    }

    private ReferenceMentions.Audience mentionAudience(ContentAccess.Context caller, UUID id) {
        return ids -> referenceReaders.readableRecipients(id, ids, caller.caller().issuer(), now());
    }

    public Body authorBody(EntryActor actor, UUID id, UUID revisionId) {
        return access.withCaller(
                actor,
                List.of(),
                caller -> {
                    var current = authority.manage(caller.caller(), id, false, null);
                    if (!authority.effectiveState(current).equals("PUBLISHED")
                            || !revisionId.equals(current.currentRevision())) missing();
                    var revision = mapper.revision(revisionId);
                    if (revision == null) missing();
                    return new Body(
                            Long.toString(current.version()), revisionId, revision.body(), null);
                });
    }

    public Body readerBody(EntryActor actor, UUID id, UUID revisionId) {
        return access.withContentReader(
                actor,
                true,
                caller -> {
                    var current = authority.read(caller.caller(), id);
                    if (current.state().equals("WITHDRAWN")
                            || !revisionId.equals(current.currentRevision())) missing();
                    var revision = mapper.revision(revisionId);
                    if (revision == null) missing();
                    var page =
                            references.read(
                                    caller.caller(),
                                    referenceSource(id, revisionId),
                                    revision.body(),
                                    true);
                    if (!current.equals(authority.read(caller.caller(), id))) conflict();
                    return new Body(
                            Long.toString(current.version()),
                            revisionId,
                            page.markdown(),
                            page.resources());
                });
    }

    static ReferenceSource referenceSource(UUID id, UUID revisionId) {
        return new ReferenceSource(ReferenceSource.Field.ANNOUNCEMENT_BODY, id, revisionId);
    }

    public boolean management(EntryActor actor, UUID id) {
        return access.withCaller(
                actor,
                List.of(),
                c -> authority.canManage(c.caller(), authority.read(c.caller(), id)));
    }

    public AnnouncementDraft draft(EntryActor actor, UUID id) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var row = authority.manage(c.caller(), id, false, null);
                    if (row.state().equals("WITHDRAWN")) missing();
                    return mapper.draft(id);
                });
    }

    private Receipt createCommand(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        scope(body.scopeKind(), body.scopeId());
        confirmed(body.confirmed());
        validKey(key);
        String title = text.title(body.title()), content = text.body(body.body());
        priority(body.priority(), body.requiresAck());
        String fingerprint = hash("CREATE", body, intervention);
        return caller(
                actor,
                intervention,
                c -> {
                    authority.manageScope(
                            c.caller(), body.scopeKind(), body.scopeId(), true, intervention);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    Instant at = now();
                    UUID id = BusinessIds.at(at);
                    var row =
                            new AnnouncementMapper.Row(
                                    id,
                                    body.scopeKind(),
                                    body.scopeKind().equals("SERVER") ? body.scopeId() : null,
                                    body.scopeKind().equals("PROJECT") ? body.scopeId() : null,
                                    "DRAFT",
                                    false,
                                    null,
                                    body.priority(),
                                    body.requiresAck(),
                                    body.visitorAdmission(),
                                    body.expiresAt(),
                                    null,
                                    0,
                                    at,
                                    at,
                                    null,
                                    null,
                                    null);
                    required(mapper.insert(row));
                    required(mapper.draftPut(new AnnouncementDraft(id, title, content, null, at)));
                    record(c, row, "ANNOUNCEMENT_CREATED", null, intervention, request, false);
                    return store(c, row, "ANNOUNCEMENT_CREATED", null, key, fingerprint);
                });
    }

    private Instant now() {
        return time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void priority(String priority, boolean ack) {
        if (!Set.of("NORMAL", "IMPORTANT", "URGENT").contains(priority)
                || ack && priority.equals("NORMAL")) invalid();
    }

    private Receipt changeCommand(
            EntryActor actor,
            UUID id,
            Change body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null || body.action() == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        if (body.notifyMentions() == null
                || body.notifyMentions().size() > 100
                || (!body.notifyMentions().isEmpty()
                        && !Set.of("PUBLISH", "CORRECT").contains(body.action()))) invalid();
        String fingerprint = hash(id, body, match, intervention);
        return caller(
                actor,
                intervention,
                c -> {
                    var initial = mapper.find(id);
                    if (initial == null) missing();
                    mapper.scopeLock(initial.scopeKind(), scopeId(initial));
                    var row = authority.manage(c.caller(), id, true, intervention);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    match(row, body.version(), match);
                    Instant at = now();
                    String state = authority.effectiveState(row), action = body.action();
                    UUID revision = row.currentRevision(), target = null;
                    boolean ever = row.everPublished();
                    String p = row.priority();
                    boolean ack = row.requiresAck(), admission = row.visitorAdmission();
                    Instant expires = row.expiresAt(), withdrawn = null;
                    Integer pin = state.equals("PUBLISHED") ? row.pinPosition() : null;
                    String explanation = null;
                    ReferenceDocuments.Prepared publishedReferences = null;
                    UUID audit = null;
                    switch (action) {
                        case "SAVE_DRAFT" -> {
                            if (!state.equals("DRAFT") && !state.equals("PUBLISHED")) conflict();
                            var draft = mapper.draft(id);
                            required(
                                    mapper.draftPut(
                                            new AnnouncementDraft(
                                                    id,
                                                    text.title(body.title()),
                                                    text.body(body.body()),
                                                    draft == null ? revision : draft.baseRevision(),
                                                    at)));
                            if (draft == null && revision != null) files.copyReferences(revision);
                        }
                        case "PUBLISH", "CORRECT" -> {
                            if (action.equals("PUBLISH")
                                    ? !state.equals("DRAFT")
                                    : !state.equals("PUBLISHED")) conflict();
                            var draft = mapper.draft(id);
                            if (draft == null || !Objects.equals(draft.baseRevision(), revision))
                                conflict();
                            if (expires != null && !at.isBefore(expires)) invalid();
                            long ordinal = 1;
                            if (revision != null) {
                                var old = mapper.revision(revision);
                                ordinal = Math.addExact(old.ordinal(), 1);
                                required(mapper.endRevision(revision, at, retain(at)));
                                mapper.endAcks(id, retain(at));
                            }
                            target = BusinessIds.at(at);
                            publishedReferences = ReferenceDocuments.prepare(draft.body());
                            required(
                                    mapper.revisionInsert(
                                            new AnnouncementMapper.Revision(
                                                    target,
                                                    id,
                                                    ordinal,
                                                    draft.title(),
                                                    draft.body(),
                                                    at,
                                                    null,
                                                    null),
                                            MarkdownSummary.extract(
                                                    publishedReferences.summarySource())));
                            revision = target;
                            files.freeze(id, revision);
                            files.clearDraft(id);
                            required(mapper.draftDelete(id));
                            ever = true;
                            state = "PUBLISHED";
                        }
                        case "PRESENTATION" -> {
                            priority(body.priority(), body.requiresAck());
                            p = body.priority();
                            ack = body.requiresAck();
                            admission = body.visitorAdmission();
                            expires = body.expiresAt();
                            if (expires != null && !at.isBefore(expires)) {
                                state = "ARCHIVED";
                                pin = null;
                            }
                            if (row.requiresAck() && !ack) mapper.endAcks(id, retain(at));
                        }
                        case "CANCEL_DRAFT" -> {
                            if (state.equals("DRAFT") || mapper.draft(id) == null) conflict();
                            files.clearDraft(id);
                            required(mapper.draftDelete(id));
                            files.discard(id, at);
                        }
                        case "ARCHIVE" -> {
                            if (!state.equals("PUBLISHED")) conflict();
                            state = "ARCHIVED";
                            pin = null;
                            mapper.endAcks(id, retain(at));
                        }
                        case "RESTORE" -> {
                            if (!state.equals("ARCHIVED")
                                    || expires != null && !at.isBefore(expires)) conflict();
                            state = "PUBLISHED";
                        }
                        case "WITHDRAW" -> {
                            if (!Set.of("PUBLISHED", "ARCHIVED").contains(state)) conflict();
                            BulletinText.plain(body.explanation());
                            if (body.explanation().isBlank()) invalid();
                            files.clearDraft(id);
                            if (mapper.draft(id) != null) required(mapper.draftDelete(id));
                            files.discard(id, at);
                            state = "WITHDRAWN";
                            pin = null;
                            withdrawn = at;
                            explanation = body.explanation();
                            audit = BusinessIds.at(at);
                            mapper.endAcks(id, retain(at));
                            if (revision != null && mapper.revision(revision).endedAt() == null)
                                required(mapper.endRevision(revision, at, retain(at)));
                        }
                        default -> invalid();
                    }
                    var changed =
                            new AnnouncementMapper.Row(
                                    id,
                                    row.scopeKind(),
                                    row.serverId(),
                                    row.projectId(),
                                    state,
                                    ever,
                                    revision,
                                    p,
                                    ack,
                                    admission,
                                    expires,
                                    pin,
                                    row.version(),
                                    row.createdAt(),
                                    at,
                                    withdrawn,
                                    explanation,
                                    audit);
                    required(mapper.update(changed));
                    if (publishedReferences != null) {
                        var source = referenceSource(id, revision);
                        references.replace(c.caller(), source, publishedReferences, true);
                        mentions.publish(
                                c.caller(),
                                source,
                                publishedReferences,
                                body.notifyMentions(),
                                mentionAudience(c, id),
                                request,
                                at);
                    }
                    if (action.equals("WITHDRAW")) mapper.anchorWithdrawal(id);
                    var after = mapper.find(id);
                    record(
                            c,
                            after,
                            "ANNOUNCEMENT_" + action,
                            target,
                            intervention,
                            request,
                            (action.equals("PUBLISH") || action.equals("CORRECT"))
                                    && (!p.equals("NORMAL") || body.notifyAudience()));
                    authority.manageScope(
                            c.caller(), row.scopeKind(), scopeId(row), true, intervention);
                    return store(c, after, "ANNOUNCEMENT_" + action, target, key, fingerprint);
                });
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private Receipt pinCommand(
            EntryActor actor,
            UUID id,
            long expected,
            Integer position,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (position != null && (position < 1 || position > 3)) invalid();
        validKey(key);
        String fingerprint = hash("PIN", id, expected, position, match, intervention);
        return caller(
                actor,
                intervention,
                c -> {
                    var initial = mapper.find(id);
                    if (initial == null) missing();
                    mapper.scopeLock(initial.scopeKind(), scopeId(initial));
                    var row = authority.manage(c.caller(), id, true, intervention);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    match(row, expected, match);
                    if (!authority.effectiveState(row).equals("PUBLISHED")) conflict();
                    mapper.clearExpiredPins(row.scopeKind(), scopeId(row), now());
                    var ordered = new ArrayList<>(mapper.pins(row.scopeKind(), scopeId(row)));
                    ordered.removeIf(x -> x.announcementId().equals(id));
                    if (position != null) {
                        if (ordered.size() >= 3 || position > ordered.size() + 1) conflict();
                        ordered.add(position - 1, row);
                    }
                    var old = mapper.pins(row.scopeKind(), scopeId(row));
                    for (var x : old) required(mapper.pin(x.announcementId(), null, now()));
                    for (int i = 0; i < ordered.size(); i++)
                        required(mapper.pin(ordered.get(i).announcementId(), i + 1, now()));
                    for (var moved : ordered)
                        if (!moved.announcementId().equals(id))
                            record(
                                    c,
                                    mapper.find(moved.announcementId()),
                                    "ANNOUNCEMENT_PIN_REORDERED",
                                    id,
                                    intervention,
                                    request,
                                    false);
                    var after = mapper.find(id);
                    authority.manageScope(
                            c.caller(), row.scopeKind(), scopeId(row), true, intervention);
                    record(
                            c,
                            after,
                            "ANNOUNCEMENT_PIN_CHANGED",
                            null,
                            intervention,
                            request,
                            false);
                    if (row.expiresAt() != null) time.before(row.expiresAt());
                    return store(c, after, "ANNOUNCEMENT_PIN_CHANGED", null, key, fingerprint);
                });
    }

    private Receipt acknowledgeCommand(
            EntryActor actor,
            UUID id,
            UUID revision,
            boolean confirmed,
            String key,
            String request) {
        confirmed(confirmed);
        validKey(key);
        String fingerprint = hash("ACK", id, revision);
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var initial = mapper.find(id);
                    if (initial == null) missing();
                    mapper.scopeLock(initial.scopeKind(), scopeId(initial));
                    authority.read(c.caller(), id);
                    var locked = mapper.lock(id);
                    if (locked == null) missing();
                    var row = authority.read(c.caller(), id);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    if (!authority.effectiveState(row).equals("PUBLISHED")
                            || !row.requiresAck()
                            || !Objects.equals(row.currentRevision(), revision)) conflict();
                    int count = mapper.ack(id, revision, c.caller().id(), now());
                    if (count == 1)
                        record(c, row, "ANNOUNCEMENT_ACKNOWLEDGED", revision, null, request, false);
                    else if (count != 0) unavailable();
                    if (row.expiresAt() != null) time.before(row.expiresAt());
                    return store(c, row, "ANNOUNCEMENT_ACKNOWLEDGED", revision, key, fingerprint);
                });
    }

    public Page<Detail> list(
            EntryActor actor,
            String kind,
            UUID scope,
            Integer requested,
            String cursor,
            boolean archived) {
        scope(kind, scope);
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var binding =
                            new ProtectedCursor.Context(
                                    "ANNOUNCEMENTS",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.proof().generation(),
                                    kind + ":" + scope,
                                    "archived=" + archived,
                                    "ID_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var scanned = mapper.list(kind, scope, page.lastId(), VisibleWindow.SCAN_LIMIT);
                    var window =
                            VisibleWindow.select(
                                    scanned,
                                    limit,
                                    row -> {
                                        boolean visible =
                                                row.state().equals("DRAFT")
                                                        ? authority.canManage(c.caller(), row)
                                                        : authority.audience(c.caller(), row);
                                        return visible
                                                && (archived
                                                        || !authority
                                                                .effectiveState(row)
                                                                .equals("ARCHIVED"));
                                    },
                                    AnnouncementMapper.Row::announcementId);
                    return new Page<>(
                            details.page(window.rows()), window.next(cursors, binding, page));
                });
    }

    public boolean creationScope(EntryActor actor, String kind, UUID id) {
        scope(kind, id);
        return access.withContentReader(
                actor,
                true,
                c -> {
                    authority.manageScope(c.caller(), kind, id, true, null);
                    return true;
                });
    }

    public List<AnnouncementCenter.SearchHit> search(
            EntryActor actor, SearchTerms query, int limit) {
        SearchTerms.requireLimit(limit);
        return access.withContentReader(actor, true, c -> search(c, query, limit, 0));
    }

    public NumberedPage<AnnouncementCenter.SearchHit> search(
            EntryActor actor, SearchTerms query, NumberedPageParameters page) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var items = search(c, query, page.limit(), page.offset());
                    try {
                        return new NumberedPage<>(
                                items,
                                mapper.countPublishedSearch(c.caller(), query, time.instant()));
                    } catch (org.springframework.dao.QueryTimeoutException failure) {
                        throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                    }
                });
    }

    private List<AnnouncementCenter.SearchHit> search(
            ContentAccess.Context c, SearchTerms query, int limit, long offset) {
        try {
            var rows = mapper.searchPublished(c.caller(), query, time.instant(), limit, offset);
            if (!rows.isEmpty()) {
                mapper.pinCenterPage(rows.stream().map(AnnouncementCenter.SearchRow::id).toList());
                if (!rows.equals(
                        mapper.searchPublished(c.caller(), query, time.instant(), limit, offset)))
                    throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
            }
            for (var row : rows) if (row.validUntil() != null) time.before(row.validUntil());
            return rows.stream().map(AnnouncementCenter.SearchRow::hit).toList();
        } catch (org.springframework.dao.QueryTimeoutException failure) {
            throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
        }
    }

    public NumberedPage<AnnouncementCenter.Item> center(
            EntryActor actor, BulletinQuery query, boolean manageable) {
        AnnouncementCenter.validateFilters(query);
        return access.withContentReader(
                actor,
                true,
                c ->
                        BulletinQuery.read(
                                time,
                                at ->
                                        mapper.center(
                                                c.caller(),
                                                query,
                                                query.paging().offset(),
                                                manageable,
                                                at),
                                mapper::pinCenterPage));
    }

    public Receipt operation(EntryActor actor, UUID operation) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var row = mapper.operationGet(operation, c.caller().id());
                    if (row == null || !now().isBefore(row.retainUntil())) missing();
                    receiptAccess(c, row);
                    return receipt(row, true);
                });
    }

    public Receipt byKey(EntryActor actor, String key) {
        validKey(key);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var saved = mapper.key(c.caller().id(), hash(key));
                    if (saved == null || saved.operationId() == null) missing();
                    var row = mapper.operationGet(saved.operationId(), c.caller().id());
                    if (row == null || !now().isBefore(row.retainUntil())) missing();
                    receiptAccess(c, row);
                    return receipt(row, true);
                });
    }

    Receipt replay(ContentAccess.Context c, String key, String fingerprint) {
        mapper.keyLock(c.caller().id(), hash(key));
        var prior = mapper.key(c.caller().id(), hash(key));
        if (prior == null) return null;
        if (prior.fingerprint() == null
                || !now().isBefore(prior.replayUntil())
                || !prior.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        var op = mapper.operationGet(prior.operationId(), c.caller().id());
        if (op == null || !now().isBefore(op.retainUntil())) missing();
        receiptAccess(c, op);
        return receipt(op, true);
    }

    Receipt store(
            ContentAccess.Context c,
            AnnouncementMapper.Row row,
            String action,
            UUID target,
            String key,
            String fingerprint) {
        Instant at = now();
        var op =
                new AnnouncementMapper.Operation(
                        BusinessIds.at(at),
                        c.caller().id(),
                        row.announcementId(),
                        action,
                        target,
                        "SUCCEEDED",
                        row.version(),
                        at,
                        retain(at));
        required(mapper.operation(op));
        required(mapper.keyInsert(c.caller().id(), hash(key), op.operationId(), fingerprint, at));
        return receipt(op, false);
    }

    private static Receipt receipt(AnnouncementMapper.Operation op, boolean repeated) {
        return new Receipt(
                op.operationId(),
                op.announcementId(),
                op.action(),
                op.targetId(),
                op.outcome(),
                op.version() == null ? null : op.version().toString(),
                op.acceptedAt(),
                repeated);
    }

    void record(
            ContentAccess.Context c,
            AnnouncementMapper.Row row,
            String action,
            UUID target,
            InterventionContext intervention,
            String request,
            boolean notify) {
        Instant at = now();
        UUID event =
                row.withdrawalAuditId() != null && action.equals("ANNOUNCEMENT_WITHDRAW")
                        ? row.withdrawalAuditId()
                        : BusinessIds.at(at);
        String reason =
                intervention == null
                        ? "CHANGE_CONFIRMED"
                        : intervention.context() + ": " + intervention.reason();
        required(
                mapper.audit(
                        event,
                        row.announcementId(),
                        c.caller().id(),
                        action,
                        target,
                        reason,
                        at,
                        retain(at)));
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                row.announcementId(),
                                "SUCCEEDED",
                                intervention == null ? "CHANGE_CONFIRMED" : "PLATFORM_INTERVENTION",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        if (intervention != null && row.projectId() != null)
            for (UUID owner : projects.owners(row.projectId()))
                required(journal.publish(event, owner, "PROJECT_ANNOUNCEMENT_INTERVENTION", at));
        if (notify) {
            final int batchSize = 100;
            UUID after = null;
            var recipients = new ArrayList<UUID>(batchSize);
            while (true) {
                var candidates = facts.activeProfilesAfter(after, batchSize);
                for (var candidate : candidates)
                    if (authority.audience(candidate, row)) recipients.add(candidate.id());
                if (!recipients.isEmpty()
                        && journal.publishToRecipients(event, recipients, action, at)
                                != recipients.size()) unavailable();
                if (candidates.size() < batchSize) break;
                recipients.clear();
                after = candidates.getLast().id();
            }
        }
    }

    private void match(AnnouncementMapper.Row row, long expected, String supplied) {
        if (supplied == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        if (expected != row.version() || !("\"" + hash(details.view(row)) + "\"").equals(supplied))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    public record Acknowledgement(UUID principalId, boolean acknowledged, Instant acknowledgedAt) {}

    public AnnouncementCenter.Confirmation confirmation(EntryActor actor, UUID id) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var row = acknowledgementTarget(c, id);
                    var before = mapper.confirmation(id, row.currentRevision(), time.instant());
                    acknowledgementTarget(c, id);
                    var current = mapper.confirmation(id, row.currentRevision(), time.instant());
                    if (current == null || !current.equals(before)) conflict();
                    if (current.validUntil() != null) time.before(current.validUntil());
                    return current.view();
                });
    }

    private AnnouncementMapper.Row acknowledgementTarget(ContentAccess.Context c, UUID id) {
        var row = authority.manage(c.caller(), id, false, null);
        if (!authority.audience(c.caller(), row)) missing();
        if (!row.requiresAck()
                || row.currentRevision() == null
                || !authority.effectiveState(row).equals("PUBLISHED")) conflict();
        if (row.expiresAt() != null) time.before(row.expiresAt());
        return row;
    }

    public Page<AnnouncementAcknowledgementRow> acknowledgements(
            EntryActor actor, UUID id, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var row = acknowledgementTarget(c, id);
                    var binding =
                            new ProtectedCursor.Context(
                                    "ANNOUNCEMENT_ACKS",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.proof().generation(),
                                    id.toString(),
                                    row.currentRevision().toString(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var before =
                            mapper.currentAckPage(
                                    id,
                                    row.currentRevision(),
                                    page.lastId(),
                                    limit + 1,
                                    time.instant());
                    acknowledgementTarget(c, id);
                    var current =
                            mapper.currentAckPage(
                                    id,
                                    row.currentRevision(),
                                    page.lastId(),
                                    limit + 1,
                                    time.instant());
                    if (!current.equals(before)) conflict();
                    boolean more = current.size() > limit;
                    var items = more ? current.subList(0, limit) : current;
                    for (var person : items) {
                        if (person.validUntil() != null) time.before(person.validUntil());
                    }
                    String next =
                            more
                                    ? cursors.next(
                                            binding,
                                            page,
                                            "PRINCIPAL",
                                            items.getLast().principalId())
                                    : null;
                    return new Page<>(
                            items.stream().map(AnnouncementCenter.AudiencePerson::view).toList(),
                            next);
                });
    }

    public Receipt intervene(
            EntryActor actor,
            UUID id,
            Change body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return change(actor, id, body, match, key, request, intervention);
    }

    private Receipt deleteDraftCommand(
            EntryActor actor,
            UUID id,
            long version,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        validKey(key);
        return caller(
                actor,
                intervention,
                c -> {
                    String fingerprint = hash("DELETE_DRAFT", id, version, match, intervention);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var row = authority.manage(c.caller(), id, true, intervention);
                    match(row, version, match);
                    if (row.everPublished() || !row.state().equals("DRAFT")) conflict();
                    record(
                            c,
                            row,
                            "ANNOUNCEMENT_DRAFT_DELETED",
                            null,
                            intervention,
                            request,
                            false);
                    required(mapper.deleteDraft(id));
                    return store(c, row, "ANNOUNCEMENT_DRAFT_DELETED", null, key, fingerprint);
                });
    }

    private Receipt draftFilesCommand(
            EntryActor actor,
            UUID id,
            long version,
            List<UUID> selected,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (selected == null
                || selected.size() > 10
                || selected.stream().anyMatch(Objects::isNull)
                || new HashSet<>(selected).size() != selected.size()) invalid();
        validKey(key);
        return caller(
                actor,
                intervention,
                c -> {
                    var row = authority.manage(c.caller(), id, true, intervention);
                    var prior =
                            replay(
                                    c,
                                    key,
                                    hash(
                                            "DRAFT_FILES",
                                            id,
                                            version,
                                            selected,
                                            match,
                                            intervention));
                    if (prior != null) return prior;
                    match(row, version, match);
                    if (mapper.draft(id) == null
                            || !Set.of("DRAFT", "PUBLISHED")
                                    .contains(authority.effectiveState(row))) conflict();
                    var available = new HashMap<UUID, AnnouncementFileMapper.File>();
                    for (var file : files.all(id)) available.put(file.fileId(), file);
                    long size = 0;
                    for (UUID file : selected) {
                        var entry = available.get(file);
                        if (entry == null) missing();
                        size = Math.addExact(size, entry.size());
                    }
                    if (size > 50_000_000) throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
                    files.clearDraft(id);
                    for (UUID file : selected) required(files.attach(id, file));
                    files.discard(id, now());
                    required(mapper.pin(id, row.pinPosition(), now()));
                    var after = mapper.find(id);
                    record(
                            c,
                            after,
                            "ANNOUNCEMENT_DRAFT_FILES_CHANGED",
                            null,
                            intervention,
                            request,
                            false);
                    return store(
                            c,
                            after,
                            "ANNOUNCEMENT_DRAFT_FILES_CHANGED",
                            null,
                            key,
                            hash("DRAFT_FILES", id, version, selected, match, intervention));
                });
    }

    public Acknowledgement ownAck(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var row = authority.read(c.caller(), id);
                    if (!row.requiresAck()
                            || row.currentRevision() == null
                            || !authority.effectiveState(row).equals("PUBLISHED")) conflict();
                    Instant at = mapper.ownAck(row.currentRevision(), c.caller().id());
                    return new Acknowledgement(c.caller().id(), at != null, at);
                });
    }

    private void receiptAccess(ContentAccess.Context c, AnnouncementMapper.Operation operation) {
        if (!operation.action().equals("ANNOUNCEMENT_DRAFT_DELETED"))
            authority.read(c.caller(), operation.announcementId());
    }

    public Receipt create(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                null,
                "ANNOUNCEMENT_CREATED",
                request,
                () -> createCommand(actor, body, key, request, intervention));
    }

    public Receipt change(
            EntryActor actor,
            UUID id,
            Change body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_CHANGED",
                request,
                () -> changeCommand(actor, id, body, match, key, request, intervention));
    }

    public Receipt pin(
            EntryActor actor,
            UUID id,
            long expected,
            Integer position,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_PIN_CHANGED",
                request,
                () -> pinCommand(actor, id, expected, position, match, key, request, intervention));
    }

    public Receipt acknowledge(
            EntryActor actor,
            UUID id,
            UUID revision,
            boolean confirmed,
            String key,
            String request) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_ACKNOWLEDGED",
                request,
                () -> acknowledgeCommand(actor, id, revision, confirmed, key, request));
    }

    public Receipt deleteDraft(
            EntryActor actor, UUID id, long version, String match, String key, String request) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_DRAFT_DELETED",
                request,
                () -> deleteDraftCommand(actor, id, version, match, key, request, null));
    }

    public Receipt draftFiles(
            EntryActor actor,
            UUID id,
            long version,
            List<UUID> selected,
            String match,
            String key,
            String request) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_DRAFT_FILES_CHANGED",
                request,
                () -> draftFilesCommand(actor, id, version, selected, match, key, request, null));
    }

    private static void scope(String kind, UUID id) {
        if (kind == null
                || !Set.of("PLATFORM", "SERVER", "PROJECT").contains(kind)
                || (kind.equals("PLATFORM") != (id == null))) invalid();
    }

    public Receipt createIntervention(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext context) {
        if (body == null || !"PROJECT".equals(body.scopeKind())) invalid();
        return create(actor, body, key, request, context);
    }

    public Receipt pinIntervention(
            EntryActor actor,
            UUID id,
            long version,
            Integer position,
            String match,
            String key,
            String request,
            InterventionContext context) {
        return pin(actor, id, version, position, match, key, request, context);
    }

    public Receipt deleteDraftIntervention(
            EntryActor actor,
            UUID id,
            long version,
            String match,
            String key,
            String request,
            InterventionContext context) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_DRAFT_DELETED",
                request,
                () -> deleteDraftCommand(actor, id, version, match, key, request, context));
    }

    public Receipt draftFilesIntervention(
            EntryActor actor,
            UUID id,
            long version,
            List<UUID> selected,
            String match,
            String key,
            String request,
            InterventionContext context) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_DRAFT_FILES_CHANGED",
                request,
                () ->
                        draftFilesCommand(
                                actor, id, version, selected, match, key, request, context));
    }

    private <T> T caller(
            EntryActor actor,
            InterventionContext intervention,
            Function<ContentAccess.Context, T> action) {
        return access.withCaller(
                actor,
                List.of(),
                c ->
                        intervention == null
                                ? action.apply(c)
                                : passwords.withRecent(actor.login(), () -> action.apply(c)));
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var principal = c.caller().id();
                    var rows = mapper.pendingActions(principal, now(), after, limit + 1);
                    var result =
                            ActionItem.visible(
                                    rows,
                                    limit,
                                    AnnouncementMapper.PendingAction::announcementId,
                                    row -> {
                                        if (!authority.audience(c.caller(), row)) return null;
                                        if (row.expiresAt() != null) time.before(row.expiresAt());
                                        return new ActionItem(
                                                row.announcementId(),
                                                row.currentRevision(),
                                                row.title(),
                                                row.updatedAt(),
                                                row.expiresAt());
                                    });
                    if (!result.rows().isEmpty()
                            && !rows.equals(
                                    mapper.pendingActions(principal, now(), after, limit + 1)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }
}
