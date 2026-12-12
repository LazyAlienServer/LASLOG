package org.las.log.identity.access;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.dao.DataAccessException;
import org.las.log.api.ApiException;
import org.las.log.time.TimeAuthority;

/** Internal consumer for a verified subject; no request-supplied identity or production route. */
public final class SsoAccessObservationService {

    public static final Duration MAX_AGE = Duration.ofMinutes(1);
    private final SsoServiceAccessClient client;
    private final JdbcSsoAccessObservationRepository repository;
    private final String issuer;
    private final TimeAuthority clock;
    private final SsoQueryAdmission admission;
    private final ConcurrentHashMap<UUID, CompletableFuture<SsoAccessObservation>> inFlight = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Timing> timings = new ConcurrentHashMap<>();

    public SsoAccessObservationService(SsoServiceAccessClient client,JdbcSsoAccessObservationRepository repository,
            String issuer,TimeAuthority clock,SsoQueryAdmission admission) {
        this.client = client;
        this.repository = repository;
        this.issuer = issuer;
        this.clock = clock;
        this.admission=admission;
    }

    public SsoAccessObservation current(UUID verifiedSubject) {
        try {
            var stored = repository.findEligible(issuer, verifiedSubject);
            if (stored.isPresent() && freshHere(stored.get())) return stored.get();
            return refresh(verifiedSubject);
        } catch (DataAccessException exception) {
            throw new SsoStateUnavailableException();
        }
    }

    /** Use an already observed identity for a post-commit action; never refresh on this path. */
    public SsoAccessObservation currentLocal(UUID verifiedSubject) {
        try {
            return repository.findEligible(issuer,verifiedSubject).filter(this::freshHere).orElseThrow(SsoStateUnavailableException::new);
        } catch (DataAccessException exception) {
            throw new SsoStateUnavailableException();
        }
    }

    /** Execute only while this process's timing and locked DB evidence are current. */
    public <T> T withCurrent(SsoAccessObservation observation, java.util.function.Supplier<T> operation) {
        Timing timing=capturedTiming(observation);
        return repository.withCurrent(observation,()->fresh(observation,timing),this::currentFresh,operation);
    }

    public <T> T withCurrentForWake(SsoAccessObservation observation, java.util.function.Supplier<T> operation) {
        Timing timing=capturedTiming(observation);
        return repository.withCurrentForWake(observation,()->fresh(observation,timing),this::currentFresh,operation);
    }

    private Timing capturedTiming(SsoAccessObservation observation) {
        var timing=timings.get(observation.queryId());
        if (timing==null || !timing.observation().equals(observation)) throw new SsoStateUnavailableException();
        return timing;
    }
    public <T>T withCurrentAll(java.util.List<SsoAccessObservation> observations,java.util.function.Supplier<T> operation) {
        var captured=new java.util.HashMap<UUID,Timing>();
        for(var observation:observations) captured.put(observation.queryId(),capturedTiming(observation));
        return repository.withCurrentAll(observations,()->observations.stream().allMatch(row->fresh(row,captured.get(row.queryId()))),this::currentFresh,operation);
    }

    /** Explicit refresh for future active-principal polling; it never serves an expired allow on failure. */
    public SsoAccessObservation refresh(UUID verifiedSubject) {
        return refresh(verifiedSubject,SsoQueryAdmission.Lane.FOREGROUND);
    }
    public SsoAccessObservation refresh(UUID verifiedSubject,SsoQueryAdmission.Lane lane) {
        var future = new CompletableFuture<SsoAccessObservation>();
        var existing = inFlight.putIfAbsent(verifiedSubject, future);
        if (existing != null) {
            try {
                SsoAccessObservation observation = existing.join();
                if (!usable(observation)) throw new SsoStateUnavailableException();
                return observation;
            } catch (RuntimeException exception) {
                throw new SsoStateUnavailableException();
            }
        }
        try {
            SsoAccessGeneration initiated = repository.generation(issuer);
            if (initiated.blocked() && initiated.stateEpoch() != null) throw new SsoStateUnavailableException();
            Instant startedAt = clock.instant();
            long startedNanos = clock.nanoTime();
            var proof=clock.proof();
            SsoAccessObservation candidate = query(verifiedSubject,lane,startedAt);
            UUID queryId = candidate.queryId();
            Timing timing=new Timing(candidate,startedNanos,proof);
            SsoAccessObservation applied;
            try{applied=repository.record(candidate,initiated,()->fresh(candidate,timing));}
            catch(ExpiredSsoObservationException expired){
                repository.recordExpiredWatermark(candidate,initiated);
                throw new SsoStateUnavailableException();
            }
            timings.entrySet().removeIf(entry -> elapsed(entry.getValue()) >= MAX_AGE.toNanos());
            if (applied.queryId().equals(queryId)) timings.put(queryId, timing);
            if (!usable(applied)) throw new SsoStateUnavailableException();
            future.complete(applied);
            return applied;
        } catch(SsoStateUnavailableException unavailable){future.completeExceptionally(unavailable);throw unavailable;}
        catch (RuntimeException exception) {
            future.completeExceptionally(new SsoStateUnavailableException());
            throw new SsoStateUnavailableException();
        } finally {
            inFlight.remove(verifiedSubject, future);
        }
    }

    /** Internal recovery primitive; caller supplies the epoch verified in the coordinated restore procedure. */
    public SsoAccessObservation reconcileEpoch(UUID verifiedSubject, UUID expectedLocalGeneration, String expectedEpoch) {
        try {
            SsoAccessGeneration initiated = repository.generation(issuer);
            if (!initiated.generation().equals(expectedLocalGeneration) || !initiated.blocked()
                    || initiated.stateEpoch() == null || expectedEpoch == null || expectedEpoch.isBlank()
                    || expectedEpoch.length() > 64 || expectedEpoch.equals(initiated.stateEpoch())) {
                throw new SsoStateUnavailableException();
            }
            Instant startedAt = clock.instant();
            long startedNanos = clock.nanoTime();
            var proof=clock.proof();
            var candidate = query(verifiedSubject,SsoQueryAdmission.Lane.FOREGROUND,startedAt);
            UUID queryId = candidate.queryId();
            Timing timing = new Timing(candidate,startedNanos,proof);
            if (!fresh(candidate, timing)) throw new SsoStateUnavailableException();
            SsoAccessObservation applied = repository.reconcileEpoch(candidate, initiated, expectedEpoch,
                    () -> fresh(candidate, timing));
            if (applied.conflicted()) throw new SsoStateUnavailableException();
            timings.put(queryId,timing);
            if (!usable(applied)) throw new SsoStateUnavailableException();
            return applied;
        } catch (RuntimeException exception) {
            throw new SsoStateUnavailableException();
        }
    }

    private SsoAccessObservation query(UUID subject,SsoQueryAdmission.Lane lane,Instant startedAt) {
        if(admission==null)return issueQuery(subject,startedAt);
        try(var permit=admission.acquire(lane)){return issueQuery(subject,startedAt);}
        catch(SsoStateUnavailableException unavailable){if(unavailable.kind()==SsoStateUnavailableException.Kind.RATE_LIMITED)admission.rateLimited(unavailable.retryAfter());throw unavailable;}
    }

    private SsoAccessObservation issueQuery(UUID subject,Instant startedAt) {
        UUID queryId = UUID.randomUUID();
        long issuanceOrder = repository.issueQueryOrder();
        return new SsoAccessObservation(issuer, subject, client.query(subject), queryId,
                issuanceOrder, startedAt, startedAt.plus(MAX_AGE), false);
    }

    private boolean usable(SsoAccessObservation observation) {
        return freshHere(observation) && repository.isCurrent(observation);
    }

    private boolean freshHere(SsoAccessObservation observation) {
        Timing timing = timings.get(observation.queryId());
        return timing != null && timing.observation().equals(observation) && fresh(observation, timing);
    }

    private boolean fresh(SsoAccessObservation observation, Timing timing) {
        Instant now;long elapsed;
        try {clock.require(timing.proof());now=clock.instant();elapsed=elapsed(timing);}
        catch(ApiException unavailable){return false;}
        boolean valid = !observation.conflicted() && elapsed >= 0 && elapsed < MAX_AGE.toNanos()
                && !now.isBefore(observation.queryStartedAt()) && now.isBefore(observation.validUntil());
        if (!valid) timings.remove(observation.queryId(), timing);
        return valid;
    }

    /** Validate only locked replacement-row eligibility; never adopt its query Timing. */
    private boolean currentFresh(SsoAccessObservation current) {
        Instant now=clock.instant();
        return !now.isBefore(current.queryStartedAt()) && now.isBefore(current.validUntil());
    }

    private long elapsed(Timing timing) { return clock.nanoTime() - timing.startedNanos(); }
    private record Timing(SsoAccessObservation observation,long startedNanos,TimeAuthority.Proof proof) { }
}
