package org.las.log.platform.governance;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper.Profile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Current ordinary authority, exact SSO evidence and an exclusive platform gate govern every
 * change.
 */
public final class PlatformAdministratorService {
    public record Administrator(
            UUID principalId,
            String issuer,
            UUID subject,
            boolean active,
            boolean member,
            boolean suspended,
            boolean usable) {}

    public record Overview(String revision, List<Administrator> administrators) {}

    public record Target(String revision, Administrator target) {}

    public record Result(UUID principalId, boolean active, String revision, boolean changed) {}

    public record AccessImpact(
            String revision,
            String action,
            Administrator target,
            List<PlatformResponsibilityParticipant.Impact> impacts,
            String impactDigest,
            String remainingUsableAdministrators) {}

    public record AccessResult(
            UUID principalId,
            boolean member,
            boolean suspended,
            String revision,
            boolean changed) {}

    private record Snapshot(
            List<Profile> administrators,
            Profile target,
            List<SsoAccessObservation> observations) {}

    private final GovernanceMapper mapper;
    private final GameExecutionQuery executions;
    private final EntryMapper entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTransaction;
    private final PlatformResponsibilityRegistry responsibilities;

    public PlatformAdministratorService(
            GovernanceMapper mapper,
            GameExecutionQuery executions,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this(
                mapper,
                executions,
                entry,
                access,
                sessions,
                passwords,
                clock,
                issuer,
                transactions,
                new PlatformResponsibilityRegistry(mapper, List.of()));
    }

    public PlatformAdministratorService(
            GovernanceMapper mapper,
            GameExecutionQuery executions,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions,
            PlatformResponsibilityRegistry responsibilities) {
        this.mapper = mapper;
        this.executions = executions;
        this.entry = entry;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        auditTransaction = new TransactionTemplate(transactions);
        auditTransaction.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.responsibilities = responsibilities;
    }

    public Overview overview(EntryActor actor) {
        var snapshot = snapshot(actor, null);
        return protectedWork(
                actor,
                snapshot,
                false,
                () ->
                        new Overview(
                                Long.toString(mapper.lockGate().revision()),
                                snapshot.administrators().stream()
                                        .map(row -> view(row, snapshot))
                                        .toList()));
    }

    public Target target(EntryActor actor, UUID target) {
        var snapshot = snapshot(actor, target);
        return protectedWork(
                actor,
                snapshot,
                false,
                () -> {
                    if (snapshot.target() == null || snapshot.target().terminal())
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return new Target(
                            Long.toString(mapper.lockGate().revision()),
                            view(snapshot.target(), snapshot));
                });
    }

    public Result change(
            EntryActor actor,
            UUID target,
            boolean active,
            String reason,
            boolean confirmed,
            String expectedRevision,
            String requestId) {
        try {
            if (target == null
                    || !confirmed
                    || reason == null
                    || reason.isBlank()
                    || reason.length() > 512
                    || reason.chars().anyMatch(Character::isISOControl)
                    || expectedRevision == null
                    || !expectedRevision.matches("0|[1-9][0-9]{0,18}"))
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            long expected;
            try {
                expected = Long.parseLong(expectedRevision);
            } catch (NumberFormatException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
            var snapshot = snapshot(actor, target);
            return protectedWork(
                    actor,
                    snapshot,
                    true,
                    () -> {
                        var gate = mapper.lockGate();
                        if (gate.revision() != expected)
                            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                        var profile = snapshot.target();
                        if (profile == null || profile.terminal())
                            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                        if (active && (!eligible(profile) || !allowed(profile, snapshot)))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        if (profile.administrator() == active)
                            return new Result(
                                    target, active, Long.toString(gate.revision()), false);
                        if (active) {
                            org.las.log.authorization.PeopleAdmission.requireTarget(
                                    entry.profileWithReadiness(target).ready());
                            if (snapshot.administrators().size() >= 100
                                    && snapshot.administrators().stream()
                                            .noneMatch(row -> row.id().equals(target)))
                                throw new ApiException(
                                        ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                            require(mapper.appoint(target, now()));
                        } else {
                            if (snapshot.administrators().stream()
                                    .noneMatch(
                                            row ->
                                                    !row.id().equals(target)
                                                            && usable(row, snapshot)))
                                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                            require(mapper.revoke(target));
                        }
                        require(mapper.advanceProfile(target));
                        require(mapper.advanceGate());
                        long revision = Math.addExact(gate.revision(), 1);
                        Instant time = now();
                        UUID event = BusinessIds.at(time);
                        require(
                                mapper.recordChange(
                                        new GovernanceMapper.Change(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                target,
                                                profile.issuer(),
                                                profile.subject(),
                                                profile.administrator(),
                                                active,
                                                revision,
                                                time)));
                        require(
                                mapper.recordReason(
                                        event,
                                        reason,
                                        time.atOffset(java.time.ZoneOffset.UTC)
                                                .plusYears(2)
                                                .toInstant()));
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                active
                                                        ? "ADMINISTRATOR_APPOINT"
                                                        : "ADMINISTRATOR_REVOKE",
                                                target,
                                                "SUCCEEDED",
                                                "CHANGE_CONFIRMED",
                                                profile.administrator() ? "ACTIVE" : "INACTIVE",
                                                active ? "ACTIVE" : "INACTIVE",
                                                requestId,
                                                time,
                                                time.atOffset(java.time.ZoneOffset.UTC)
                                                        .plusYears(2)
                                                        .toInstant())));
                        var recipients = new java.util.TreeSet<UUID>();
                        recipients.add(target);
                        snapshot.administrators().forEach(row -> recipients.add(row.id()));
                        mapper.administrators().forEach(row -> recipients.add(row.id()));
                        for (var recipient : recipients)
                            require(
                                    entry.publish(
                                            event,
                                            recipient,
                                            "PLATFORM_ADMINISTRATOR_CHANGED",
                                            time));
                        return new Result(target, active, Long.toString(revision), true);
                    });
        } catch (ApiException denied) {
            failure(actor, target, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SecurityStateException expired) {
            failure(actor, target, requestId, "DENIED", "RECENT_AUTHENTICATION_REQUIRED");
            throw expired;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public AccessImpact accessImpact(EntryActor actor, UUID target, String action) {
        var selected = action(action);
        var snapshot = snapshot(actor, target);
        return protectedWork(
                actor,
                snapshot,
                false,
                () -> impact(selected, snapshot, mapper.lockGate().revision()));
    }

    public AccessResult changeAccess(
            EntryActor actor,
            UUID target,
            String action,
            String reason,
            boolean confirmed,
            String expectedRevision,
            String expectedImpactDigest,
            String requestId) {
        return changeAccessOutcome(
                        actor,
                        target,
                        action,
                        reason,
                        confirmed,
                        expectedRevision,
                        expectedImpactDigest,
                        requestId)
                .data();
    }

    public GameExecutionStatus.Outcome<AccessResult> changeAccessOutcome(
            EntryActor actor,
            UUID target,
            String action,
            String reason,
            boolean confirmed,
            String expectedRevision,
            String expectedImpactDigest,
            String requestId) {
        try {
            var selected = action(action);
            if (target == null
                    || !confirmed
                    || reason == null
                    || reason.isBlank()
                    || reason.length() > 512
                    || reason.chars().anyMatch(Character::isISOControl)
                    || expectedRevision == null
                    || !expectedRevision.matches("0|[1-9][0-9]{0,18}")
                    || expectedImpactDigest == null
                    || !expectedImpactDigest.matches("[0-9a-f]{64}"))
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            long expected;
            try {
                expected = Long.parseLong(expectedRevision);
            } catch (NumberFormatException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
            var snapshot = snapshot(actor, target);
            return protectedWork(
                    actor,
                    snapshot,
                    true,
                    () -> {
                        var gate = mapper.lockGate();
                        if (gate.revision() != expected)
                            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                        var preview = impact(selected, snapshot, gate.revision());
                        if (!preview.impactDigest().equals(expectedImpactDigest))
                            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                        var profile = snapshot.target();
                        boolean member =
                                selected == PlatformAccessAction.DEMOTE ? false : profile.member();
                        boolean suspended =
                                switch (selected) {
                                    case SUSPEND -> true;
                                    case RESTORE_ACCESS -> false;
                                    case DEMOTE -> profile.suspended();
                                };
                        if (member == profile.member() && suspended == profile.suspended()) {
                            if (!preview.impacts().isEmpty())
                                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                            return accessResult(
                                    target,
                                    member,
                                    suspended,
                                    Long.toString(gate.revision()),
                                    false);
                        }
                        if ((selected == PlatformAccessAction.SUSPEND
                                        || selected == PlatformAccessAction.DEMOTE)
                                && profile.administrator()
                                && snapshot.administrators().stream()
                                        .noneMatch(
                                                row ->
                                                        !row.id().equals(target)
                                                                && usable(row, snapshot)))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        var owned =
                                preview.impacts().stream()
                                        .filter(i -> !i.domain().equals("platform"))
                                        .toList();
                        var recipients =
                                new java.util.TreeSet<UUID>(
                                        responsibilities.apply(target, selected, owned));
                        Instant time = now();
                        UUID event = BusinessIds.at(time);
                        long revision = Math.addExact(mapper.lockGate().revision(), 1);
                        if (selected == PlatformAccessAction.DEMOTE && profile.administrator()) {
                            require(mapper.revoke(target));
                            require(
                                    mapper.recordChange(
                                            new GovernanceMapper.Change(
                                                    event,
                                                    actor.issuer(),
                                                    actor.subject(),
                                                    target,
                                                    profile.issuer(),
                                                    profile.subject(),
                                                    true,
                                                    false,
                                                    revision,
                                                    time)));
                            require(
                                    mapper.recordReason(
                                            event,
                                            reason,
                                            time.atOffset(java.time.ZoneOffset.UTC)
                                                    .plusYears(2)
                                                    .toInstant()));
                        }
                        require(mapper.accessState(target, member, suspended));
                        require(mapper.advanceGate());
                        require(
                                mapper.recordAccessChange(
                                        new GovernanceMapper.AccessChange(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                target,
                                                selected.name(),
                                                profile.member(),
                                                member,
                                                profile.suspended(),
                                                suspended,
                                                revision,
                                                preview.impactDigest(),
                                                reason,
                                                time,
                                                time.atOffset(java.time.ZoneOffset.UTC)
                                                        .plusYears(2)
                                                        .toInstant())));
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                "PLATFORM_" + selected.name(),
                                                target,
                                                "SUCCEEDED",
                                                "CHANGE_CONFIRMED",
                                                profile.member() ? "MEMBER" : "VISITOR",
                                                member ? "MEMBER" : "VISITOR",
                                                requestId,
                                                time,
                                                time.atOffset(java.time.ZoneOffset.UTC)
                                                        .plusYears(2)
                                                        .toInstant())));
                        recipients.add(target);
                        snapshot.administrators().forEach(row -> recipients.add(row.id()));
                        for (var recipient : recipients)
                            require(
                                    entry.publish(
                                            event,
                                            recipient,
                                            selected == PlatformAccessAction.DEMOTE
                                                    ? "PLATFORM_MEMBERSHIP_REMOVED"
                                                    : "PLATFORM_ACCESS_CHANGED",
                                            time));
                        return accessResult(
                                target, member, suspended, Long.toString(revision), true);
                    });
        } catch (ApiException denied) {
            failure(
                    actor,
                    target,
                    requestId,
                    "PLATFORM_ACCESS_CHANGE_ATTEMPT",
                    "DENIED",
                    denied.code().name());
            throw denied;
        } catch (SecurityStateException expired) {
            failure(
                    actor,
                    target,
                    requestId,
                    "PLATFORM_ACCESS_CHANGE_ATTEMPT",
                    "DENIED",
                    "RECENT_AUTHENTICATION_REQUIRED");
            throw expired;
        } catch (SsoStateUnavailableException unavailable) {
            failure(
                    actor,
                    target,
                    requestId,
                    "PLATFORM_ACCESS_CHANGE_ATTEMPT",
                    "UNAVAILABLE",
                    "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException unavailable) {
            failure(
                    actor,
                    target,
                    requestId,
                    "PLATFORM_ACCESS_CHANGE_ATTEMPT",
                    "UNAVAILABLE",
                    "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private GameExecutionStatus.Outcome<AccessResult> accessResult(
            UUID target, boolean member, boolean suspended, String revision, boolean changed) {
        return new GameExecutionStatus.Outcome<>(
                new AccessResult(target, member, suspended, revision, changed),
                GameExecutionStatus.forMutation(executions.forPrincipal(target)));
    }

    /**
     * Only caller SSO is required: a denied/deleted target is precisely whose cleanup must be
     * inspected.
     */
    public GameExecutionStatus executionStatus(EntryActor actor, UUID target) {
        var snapshot = snapshot(actor, null);
        return protectedWork(
                actor,
                snapshot,
                false,
                () -> {
                    if (target == null || mapper.profile(target) == null)
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return GameExecutionStatus.from(executions.forPrincipal(target));
                });
    }

    private AccessImpact impact(PlatformAccessAction action, Snapshot snapshot, long revision) {
        var target = snapshot.target();
        if (target == null || target.terminal())
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (!target.issuer().equals(issuer))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var impacts =
                new java.util.ArrayList<PlatformResponsibilityParticipant.Impact>(
                        responsibilities.preview(target.id(), action));
        if (action == PlatformAccessAction.DEMOTE) {
            if (target.member())
                impacts.add(
                        new PlatformResponsibilityParticipant.Impact(
                                "platform",
                                target.id(),
                                "END_MEMBERSHIP",
                                Long.toString(target.revision())));
            if (target.administrator())
                impacts.add(
                        new PlatformResponsibilityParticipant.Impact(
                                "platform",
                                target.id(),
                                "REVOKE_PLATFORM_ADMINISTRATOR",
                                Long.toString(target.revision())));
        } else if (action == PlatformAccessAction.SUSPEND && !target.suspended())
            impacts.add(
                    new PlatformResponsibilityParticipant.Impact(
                            "platform",
                            target.id(),
                            "BLOCK_PROTECTED_ACCESS",
                            Long.toString(target.revision())));
        else if (action == PlatformAccessAction.RESTORE_ACCESS && target.suspended())
            impacts.add(
                    new PlatformResponsibilityParticipant.Impact(
                            "platform",
                            target.id(),
                            "RESTORE_PROTECTED_ACCESS",
                            Long.toString(target.revision())));
        var ordered =
                impacts.stream()
                        .sorted(
                                java.util.Comparator.comparing(
                                                PlatformResponsibilityParticipant.Impact::domain)
                                        .thenComparing(i -> i.resourceId().toString())
                                        .thenComparing(
                                                PlatformResponsibilityParticipant.Impact::effect))
                        .toList();
        String canonical =
                action.name()
                        + "|"
                        + revision
                        + "|"
                        + target.id()
                        + "|"
                        + target.issuer()
                        + "|"
                        + target.subject()
                        + "|"
                        + target.revision()
                        + "|"
                        + target.member()
                        + "|"
                        + target.suspended()
                        + "|"
                        + target.administrator()
                        + "|domains="
                        + String.join(",", responsibilities.domains())
                        + ordered.stream()
                                .map(
                                        i ->
                                                "|"
                                                        + i.domain()
                                                        + ":"
                                                        + i.resourceId()
                                                        + ":"
                                                        + i.effect()
                                                        + ":"
                                                        + i.version())
                                .collect(java.util.stream.Collectors.joining());
        String digest;
        try {
            digest =
                    java.util.HexFormat.of()
                            .formatHex(
                                    java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    canonical.getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException();
        }
        long remaining =
                snapshot.administrators().stream()
                        .filter(
                                row ->
                                        usable(row, snapshot)
                                                && (!(action == PlatformAccessAction.DEMOTE
                                                                || action
                                                                        == PlatformAccessAction
                                                                                .SUSPEND)
                                                        || !row.id().equals(target.id())))
                        .count();
        return new AccessImpact(
                Long.toString(revision),
                action.name(),
                view(target, snapshot),
                ordered,
                digest,
                Long.toString(remaining));
    }

    private static PlatformAccessAction action(String value) {
        try {
            return PlatformAccessAction.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private Snapshot snapshot(EntryActor actor, UUID target) {
        // Preflight authority before enumerating/querying other identities, then reauthorize under
        // the gate.
        var observed = access.current(actor.subject());
        if (!actor.issuer().equals(issuer) || !observed.issuer().equals(issuer))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (observed.state().decision()
                                            != SsoAccessState.Decision.ALLOWED)
                                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!entry.shareGate())
                                        throw new ApiException(
                                                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                    administrator(actor);
                                    return null;
                                }));
        var rows = mapper.administrators();
        if (rows.size() > 100) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var profile = target == null ? null : mapper.profile(target);
        var observations = new java.util.LinkedHashMap<UUID, SsoAccessObservation>();
        observations.put(actor.subject(), observed);
        for (var row : rows) if (row.administrator() && eligible(row)) observe(row, observations);
        if (profile != null && eligible(profile)) observe(profile, observations);
        return new Snapshot(rows, profile, List.copyOf(observations.values()));
    }

    private void observe(Profile row, java.util.Map<UUID, SsoAccessObservation> observations) {
        if (!row.issuer().equals(issuer))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        observations.computeIfAbsent(row.subject(), access::current);
    }

    private <T> T protectedWork(
            EntryActor actor, Snapshot snapshot, boolean recent, Supplier<T> work) {
        return access.withCurrentAll(
                snapshot.observations(),
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    var observed =
                                            snapshot.observations().stream()
                                                    .filter(
                                                            row ->
                                                                    row.subject()
                                                                            .equals(
                                                                                    actor
                                                                                            .subject()))
                                                    .findFirst()
                                                    .orElseThrow();
                                    if (observed.state().decision()
                                            != SsoAccessState.Decision.ALLOWED)
                                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    Supplier<T> command =
                                            () -> {
                                                var gate = mapper.lockGate();
                                                administrator(actor);
                                                if (!gate.initialized())
                                                    throw new ApiException(
                                                            ApiErrorCode.STATE_CONFLICT);
                                                if (!mapper.administrators()
                                                                .equals(snapshot.administrators())
                                                        || (snapshot.target() != null
                                                                && !java.util.Objects.equals(
                                                                        mapper.profile(
                                                                                snapshot.target()
                                                                                        .id()),
                                                                        snapshot.target())))
                                                    throw new ApiException(
                                                            ApiErrorCode.STATE_CONFLICT);
                                                return work.get();
                                            };
                                    return recent
                                            ? passwords.withRecent(actor.login(), command)
                                            : command.get();
                                }));
    }

    private void administrator(EntryActor actor) {
        var principal = entry.findPrincipal(actor.issuer(), actor.subject());
        if (principal == null) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        // The shared-gate phase is a rejection-only point read; the command checks again under the
        // exclusive gate.
        var profile = entry.profileWithReadiness(principal.id());
        if (profile != null && profile.suspended())
            throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (profile == null || principal.terminal() || !entry.activeAdministrator(principal.id()))
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        org.las.log.authorization.PeopleAdmission.requireCaller(profile.ready());
    }

    private boolean allowed(Profile row, Snapshot snapshot) {
        return snapshot.observations().stream()
                .anyMatch(
                        o ->
                                o.subject().equals(row.subject())
                                        && o.state().decision() == SsoAccessState.Decision.ALLOWED);
    }

    private boolean usable(Profile row, Snapshot snapshot) {
        return row.administrator() && eligible(row) && allowed(row, snapshot);
    }

    private static boolean eligible(Profile row) {
        return row.member() && !row.suspended() && !row.terminal();
    }

    private Administrator view(Profile row, Snapshot snapshot) {
        return new Administrator(
                row.id(),
                row.issuer(),
                row.subject(),
                row.administrator(),
                row.member(),
                row.suspended(),
                usable(row, snapshot));
    }

    private void failure(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        failure(actor, target, requestId, "ADMINISTRATOR_CHANGE_ATTEMPT", outcome, reason);
    }

    private void failure(
            EntryActor actor,
            UUID target,
            String requestId,
            String action,
            String outcome,
            String reason) {
        try {
            auditTransaction.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                action,
                                                target,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
