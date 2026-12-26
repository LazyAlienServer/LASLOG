package org.las.log.reference;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.time.TimeAuthority;

public final class BulletinReferenceOwner
        implements ReferenceResolver.Owner,
                ReferenceBacklinks.Owner,
                ReferenceMentions.PublicationAudience {
    private final ReferenceKey.Kind kind;
    private final BulletinReferenceMapper rows;
    private final TimeAuthority time;

    public BulletinReferenceOwner(
            ReferenceKey.Kind kind, BulletinReferenceMapper rows, TimeAuthority time) {
        if (kind != ReferenceKey.Kind.ANNOUNCEMENT && kind != ReferenceKey.Kind.POLL)
            throw new IllegalArgumentException();
        this.kind = kind;
        this.rows = rows;
        this.time = time;
    }

    @Override
    public ReferenceKey.Kind kind() {
        return kind;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        return qualified(() -> read(reader, ids, null, null, 0)).stream()
                .map(this::projection)
                .toList();
    }

    @Override
    public Set<UUID> readableRecipients(
            UUID source, Set<UUID> requested, String issuer, Instant at) {
        return Set.copyOf(
                kind == ReferenceKey.Kind.ANNOUNCEMENT
                        ? rows.announcementReaders(source, requested, issuer, at)
                        : rows.pollReaders(source, requested, issuer, at));
    }

    @Override
    public ReferenceSource.Field field() {
        return kind == ReferenceKey.Kind.ANNOUNCEMENT
                ? ReferenceSource.Field.ANNOUNCEMENT_BODY
                : ReferenceSource.Field.POLL_DESCRIPTION;
    }

    @Override
    public List<ReferenceBacklinks.Link> readableSources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        return qualified(() -> read(reader, null, target, after, limit)).stream()
                .map(row -> new ReferenceBacklinks.Link(field(), row.id(), null, row.title()))
                .toList();
    }

    private List<BulletinReferenceMapper.Target> qualified(
            Supplier<List<BulletinReferenceMapper.Target>> read) {
        var initial = read.get();
        var keys = initial.stream().map(BulletinReferenceMapper.Target::id).toList();
        var pinned =
                keys.isEmpty()
                        ? List.<UUID>of()
                        : kind == ReferenceKey.Kind.ANNOUNCEMENT
                                ? rows.pinAnnouncements(keys)
                                : rows.pinPolls(keys);
        if (!keys.equals(pinned) || !initial.equals(read.get()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        for (var row : initial) if (row.until() != null) time.before(row.until());
        return initial;
    }

    private ReferenceProjection projection(BulletinReferenceMapper.Target row) {
        return new ReferenceProjection(
                kind, row.id(), row.projectId(), row.title(), null, row.state(), null);
    }

    private List<BulletinReferenceMapper.Target> read(
            ResourceReader reader, Set<UUID> ids, ReferenceKey target, UUID after, int limit) {
        return kind == ReferenceKey.Kind.ANNOUNCEMENT
                ? rows.announcements(reader, ids, time.instant(), target, after, limit)
                : rows.polls(reader, ids, time.instant(), target, after, limit);
    }
}
