package org.las.log.identity.access;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import org.springframework.dao.DataAccessException;

/** Internal consumer for a verified subject; no request-supplied identity or production route. */
public final class SsoAccessObservationService {

    public static final Duration MAX_AGE = Duration.ofMinutes(1);
    private final SsoServiceAccessClient client;
    private final JdbcSsoAccessObservationRepository repository;
    private final String issuer;
    private final org.las.log.time.TimeAuthority clock;
    private final LongSupplier nanoTime;
    private final SsoQueryAdmission admission;
    private final ConcurrentHashMap<UUID, CompletableFuture<SsoAccessObservation>> inFlight = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Timing> timings = new ConcurrentHashMap<>();

    public SsoAccessObservationService(SsoServiceAccessClient client,JdbcSsoAccessObservationRepository repository,
            String issuer,org.las.log.time.TimeAuthority clock,SsoQueryAdmission admission) {
        this.client = client;
        this.repository = repository;
        this.issuer = issuer;
        this.clock = clock;
        this.nanoTime = clock::nanoTime;
        this.admission=admission;
    }

    public SsoAccessObservation current(UUID verifiedSubject) {
        try {
            var stored = repository.find(issuer, verifiedSubject);
            if (stored.isPresent() && usable(stored.get())) return stored.get();
            return refresh(verifiedSubject);
        } catch (DataAccessException exception) {
            throw new SsoStateUnavailableException();
        }
    }

    /** Execute only while this process's timing and locked DB evidence are current. */
    public <T> T withCurrent(SsoAccessObservation observation, java.util.function.Supplier<T> operation) {
        Timing timing=timings.get(observation.queryId());
        if (!issuer.equals(observation.issuer()) || timing==null) throw new SsoStateUnavailableException();
        return repository.withCurrent(observation,()->fresh(observation,timing),this::currentFresh,operation);
    }
    public <T>T withCurrentAll(java.util.List<SsoAccessObservation> observations,java.util.function.Supplier<T> operation) {
        var captured=new java.util.HashMap<UUID,Timing>();
        for(var observation:observations) {
            var timing=timings.get(observation.queryId());
            if(!issuer.equals(observation.issuer()) || timing==null)throw new SsoStateUnavailableException();captured.put(observation.queryId(),timing);
        }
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
            long startedNanos = nanoTime.getAsLong();
            var proof=clock.proof();
            UUID queryId = UUID.randomUUID();
            SsoAccessState state = query(verifiedSubject,lane);
            SsoAccessObservation candidate = new SsoAccessObservation(issuer, verifiedSubject, state, queryId,
                    startedAt, startedAt.plus(MAX_AGE), false);
            Timing timing=new Timing(startedAt,startedNanos,proof);
            SsoAccessObservation applied;
            try{applied=repository.record(candidate,initiated,()->fresh(candidate,timing));}
            catch(ExpiredSsoObservationException expired){
                repository.recordExpiredWatermark(candidate,initiated);
                throw new SsoStateUnavailableException();
            }
            catch(org.las.log.api.ApiException clockFailure){
                if(clock.ready())throw clockFailure;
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
            long startedNanos = nanoTime.getAsLong();
            var proof=clock.proof();
            UUID queryId = UUID.randomUUID();
            SsoAccessState state = query(verifiedSubject,SsoQueryAdmission.Lane.FOREGROUND);
            var candidate = new SsoAccessObservation(issuer, verifiedSubject, state, queryId,
                    startedAt, startedAt.plus(MAX_AGE), false);
            Timing timing = new Timing(startedAt,startedNanos,proof);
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

    private SsoAccessState query(UUID subject,SsoQueryAdmission.Lane lane) {
        if(admission==null)return client.query(subject);
        var acquired=admission.acquire(lane);
        try(var permit=acquired){return client.query(subject);}
        catch(SsoStateUnavailableException unavailable){if(unavailable.kind()==SsoStateUnavailableException.Kind.RATE_LIMITED)admission.rateLimited(unavailable.retryAfter());throw unavailable;}
    }

    private boolean usable(SsoAccessObservation observation) {
        Timing timing = timings.get(observation.queryId());
        return timing != null && fresh(observation, timing) && repository.isCurrent(observation);
    }

    private boolean fresh(SsoAccessObservation observation, Timing timing) {
        Instant now;long elapsed;
        try {clock.require(timing.proof());now=clock.instant();elapsed=elapsed(timing);clock.before(observation.validUntil());}
        catch(org.las.log.api.ApiException unavailable){timings.remove(observation.queryId(),timing);return false;}
        if(elapsed<0)return false;
        return !observation.conflicted()
                && elapsed < MAX_AGE.toNanos()
                && !now.isBefore(observation.queryStartedAt()) && now.isBefore(observation.validUntil());
    }

    /** Validate only locked replacement-row eligibility; never adopt its query Timing. */
    private boolean currentFresh(SsoAccessObservation current) {
        try {
            Instant now=clock.instant();clock.before(current.validUntil());
            return !now.isBefore(current.queryStartedAt()) && now.isBefore(current.validUntil());
        } catch(org.las.log.api.ApiException unavailable) { return false; }
    }

    private long elapsed(Timing timing) { return nanoTime.getAsLong() - timing.startedNanos(); }
    private record Timing(Instant startedAt,long startedNanos,org.las.log.time.TimeAuthority.Proof proof) { }
}
