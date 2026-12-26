package org.las.log.overview;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.*;
import org.las.log.announcement.AnnouncementService;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.session.OwnSecurityService;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.server.ServerManagementService;
import org.las.log.server.ServerRulesAcceptanceService;
import org.las.log.work.WorkService;

/** Each section runs the owner's authorized read. No shared write transaction or HTTP fan-out. */
public final class HomeOverview {
    public enum Section {
        PROFILE,
        IDENTITIES,
        SERVERS,
        PROJECTS,
        WORKS,
        ANNOUNCEMENTS,
        MANAGEMENT
    }

    public enum Status {
        DATA,
        EMPTY,
        RESTRICTED,
        UNAVAILABLE
    }

    public record Card(
            UUID id,
            String title,
            String detail,
            Instant at,
            @JsonInclude(JsonInclude.Include.NON_NULL) String gameName,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean defaultDisplay,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean hasAvatar) {
        Card(UUID id, String title, String detail, Instant at) {
            this(id, title, detail, at, null, null, null);
        }
    }

    public record Block(Status status, List<Card> items) {
        static Block of(List<Card> items) {
            return new Block(items.isEmpty() ? Status.EMPTY : Status.DATA, items);
        }

        static Block missing(Status status) {
            return new Block(status, List.of());
        }
    }

    public record View(PlatformEntryService.EntryState entry, Map<Section, Block> sections) {}

    private final PlatformEntryService entry;
    private final PlatformProfileService profiles;
    private final OwnSecurityService security;
    private final ServerRulesAcceptanceService servers;
    private final ServerManagementService management;
    private final ProjectQueryService projects;
    private final WorkService works;
    private final AnnouncementService announcements;

    public HomeOverview(
            PlatformEntryService entry,
            PlatformProfileService profiles,
            OwnSecurityService security,
            ServerRulesAcceptanceService servers,
            ServerManagementService management,
            ProjectQueryService projects,
            WorkService works,
            AnnouncementService announcements) {
        this.entry = entry;
        this.profiles = profiles;
        this.security = security;
        this.servers = servers;
        this.management = management;
        this.projects = projects;
        this.works = works;
        this.announcements = announcements;
    }

    public View read(EntryActor actor, String requestId, Set<Section> requested) {
        var before = entry.entry(actor, requestId);
        var blocks = new EnumMap<Section, Block>(Section.class);
        boolean ready = before.initialization().state().equals("READY");
        for (var section : requested) {
            if (!ready) {
                blocks.put(section, Block.missing(Status.RESTRICTED));
                continue;
            }
            try {
                blocks.put(section, query(actor, before, section));
            } catch (ApiException failure) {
                // Never downgrade login, SSO, platform or authorization uncertainty to a partial
                // success.
                blocks.put(
                        section,
                        switch (failure.code()) {
                            case ACCESS_DENIED, RESOURCE_NOT_FOUND ->
                                    Block.missing(Status.RESTRICTED);
                            case STATE_CONFLICT,
                                    FILE_STORAGE_UNAVAILABLE,
                                    PROFILE_LOOKUP_UNAVAILABLE ->
                                    Block.missing(Status.UNAVAILABLE);
                            default -> throw failure;
                        });
            }
        }
        if (ready && !before.equals(entry.entry(actor, requestId)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return new View(before, Collections.unmodifiableMap(blocks));
    }

    private Block query(
            EntryActor actor, PlatformEntryService.EntryState current, Section section) {
        return switch (section) {
            case PROFILE -> {
                var view = profiles.read(actor);
                if (!view.principalId().equals(current.principalId()))
                    throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                yield Block.of(
                        List.of(
                                new Card(
                                        view.principalId(),
                                        view.displayName(),
                                        view.handle(),
                                        view.enteredAt(),
                                        null,
                                        null,
                                        view.hasAvatar())));
            }
            case IDENTITIES ->
                    Block.of(
                            security.workspaceIdentities(actor).stream()
                                    .map(
                                            i ->
                                                    new Card(
                                                            i.identityUuid(),
                                                            i.mode(),
                                                            null,
                                                            i.linkedAt(),
                                                            i.gameName(),
                                                            i.defaultDisplay(),
                                                            null))
                                    .toList());
            case SERVERS -> {
                var available = servers.access(actor);
                if (!available.qualificationOwnerAvailable()
                        && current.relationship().equals("VISITOR"))
                    yield Block.missing(Status.UNAVAILABLE);
                yield Block.of(
                        available.items().stream()
                                .limit(6)
                                .map(
                                        s ->
                                                new Card(
                                                        s.serverId(),
                                                        s.name(),
                                                        s.status().name(),
                                                        s.deadline()))
                                .toList());
            }
            case PROJECTS ->
                    Block.of(
                            projects.list(actor, "MINE", 3, null).items().stream()
                                    .map(
                                            p ->
                                                    new Card(
                                                            p.projectId(),
                                                            p.name(),
                                                            p.lifecycle(),
                                                            p.createdAt()))
                                    .toList());
            case WORKS ->
                    Block.of(
                            works
                                    .list(
                                            actor,
                                            new WorkService.ListQuery(
                                                    "MINE", null, null, null, 3, null))
                                    .items()
                                    .stream()
                                    .map(
                                            w ->
                                                    new Card(
                                                            w.workId(),
                                                            w.title(),
                                                            w.state(),
                                                            w.updatedAt()))
                                    .toList());
            case ANNOUNCEMENTS ->
                    Block.of(
                            announcements.publishedPreview(actor).stream()
                                    .filter(a -> a.state().equals("PUBLISHED"))
                                    .map(
                                            a ->
                                                    new Card(
                                                            a.announcementId(),
                                                            a.title(),
                                                            a.priority(),
                                                            a.updatedAt()))
                                    .toList());
            case MANAGEMENT -> {
                var links = new ArrayList<Card>(2);
                if (current.administrator())
                    links.add(new Card(current.principalId(), "PLATFORM", null, null));
                else if (current.relationship().equals("MEMBER")) {
                    if (!management.managed(actor).items().isEmpty())
                        links.add(new Card(current.principalId(), "SERVER", null, null));
                    if (!projects.list(actor, "MANAGEABLE", 1, null).items().isEmpty())
                        links.add(new Card(current.principalId(), "PROJECT", null, null));
                }
                yield Block.of(List.copyOf(links));
            }
        };
    }
}
