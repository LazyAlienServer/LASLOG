package org.las.log.gateway.binding;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.gateway.binding.infrastructure.ManagedMinecraftHistoryMapper;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class ManagedMinecraftHistory {
    public record Account(
            String mode,
            String gameName,
            boolean defaultDisplay,
            Instant linkedAt,
            Instant lastObservedAt,
            Long playtimeSeconds) {}

    public record Connection(String mode, Instant confirmedAt, Instant endedAt) {}

    private final PlatformProfileService profiles;
    private final MinecraftDisplay display;
    private final ManagedMinecraftHistoryMapper mapper;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    public ManagedMinecraftHistory(
            PlatformProfileService profiles,
            MinecraftDisplay display,
            ManagedMinecraftHistoryMapper mapper,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.profiles = profiles;
        this.display = display;
        this.mapper = mapper;
        this.cursors = cursors;
        this.time = time;
    }

    public AdminHistoryPage<Account> accounts(
            EntryActor actor, String selector, Integer limit, String cursor) {
        return profiles.managedRead(
                actor,
                selector,
                (caller, target) -> {
                    var id = target.principalId();
                    var page =
                            AdminHistoryPage.read(
                                    cursors,
                                    actor,
                                    caller,
                                    "MANAGED_MINECRAFT_ACCOUNTS",
                                    id.toString(),
                                    limit,
                                    cursor,
                                    (after, size) ->
                                            display
                                                    .bindings(id, after.time(), after.id(), size)
                                                    .stream()
                                                    .map(BindingPosition::new)
                                                    .toList());
                    return new AdminHistoryPage<>(
                            page.items().stream()
                                    .map(
                                            row -> {
                                                var b = row.binding();
                                                return new Account(
                                                        b.mode(),
                                                        b.gameName(),
                                                        b.defaultDisplay(),
                                                        b.linkedAt(),
                                                        b.lastObservedAt(),
                                                        b.playtimeSeconds());
                                            })
                                    .toList(),
                            page.nextCursor());
                });
    }

    public AdminHistoryPage<Connection> connections(
            EntryActor actor, String selector, Integer limit, String cursor) {
        return profiles.managedRead(
                actor,
                selector,
                (caller, target) -> {
                    var id = target.principalId();
                    var page =
                            AdminHistoryPage.read(
                                    cursors,
                                    actor,
                                    caller,
                                    "MANAGED_MINECRAFT_CONNECTIONS",
                                    id.toString(),
                                    limit,
                                    cursor,
                                    (after, size) ->
                                            mapper.connections(
                                                    id,
                                                    time.instant().minus(Duration.ofDays(90)),
                                                    after,
                                                    size));
                    var deadline =
                            page.items().stream()
                                    .map(ManagedMinecraftHistoryMapper.Row::retainedUntil)
                                    .filter(java.util.Objects::nonNull)
                                    .min(Instant::compareTo);
                    deadline.ifPresent(time::before);
                    return new AdminHistoryPage<>(
                            page.items().stream()
                                    .map(
                                            row ->
                                                    new Connection(
                                                            row.mode(),
                                                            row.confirmedAt(),
                                                            row.endedAt()))
                                    .toList(),
                            page.nextCursor());
                });
    }

    private record BindingPosition(
            org.las.log.identity.session.OwnMinecraftIdentities.Binding binding)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return binding.linkedAt();
        }

        @Override
        public UUID positionId() {
            return binding.linkRef();
        }
    }
}
