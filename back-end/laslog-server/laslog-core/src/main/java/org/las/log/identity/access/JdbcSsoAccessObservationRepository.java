package org.las.log.identity.access;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Repository
public class JdbcSsoAccessObservationRepository {

    private final JdbcClient jdbc;

    public JdbcSsoAccessObservationRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public long issueQueryOrder() {
        return jdbc.sql("SELECT nextval('laslog.sso_access_issuance_order')").query(Long.class).single();
    }

    public Optional<SsoAccessObservation> find(String issuer, UUID subject) {
        return find(issuer, subject, false);
    }

    /** Materialize the eligible observation and the issuer barrier at the same PostgreSQL snapshot. */
    Optional<SsoAccessObservation> findEligible(String issuer, UUID subject) {
        return find(issuer, subject, true);
    }

    private Optional<SsoAccessObservation> find(String issuer, UUID subject, boolean eligibleOnly) {
        return jdbc.sql("""
                SELECT o.*
                  FROM laslog.observed_sso_access o
                  JOIN laslog.sso_access_epoch_barrier b ON b.issuer = o.issuer
                 WHERE o.issuer = :issuer AND o.subject = :subject
                   AND b.blocked = false AND b.current_epoch = o.state_epoch
                """ + (eligibleOnly ? " AND NOT o.conflicted AND o.security_effects_eligible" : ""))
                .param("issuer", issuer).param("subject", subject).query(this::map).optional();
    }

    @Transactional
    public SsoAccessGeneration generation(String issuer) {
        jdbc.sql("""
                INSERT INTO laslog.sso_access_epoch_barrier(issuer, generation, blocked)
                VALUES (:issuer, :generation, true) ON CONFLICT (issuer) DO NOTHING
                """).param("issuer", issuer).param("generation", UUID.randomUUID()).update();
        return epoch(issuer, false);
    }

    public boolean isCurrent(SsoAccessObservation observation) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM laslog.observed_sso_access o
                    JOIN laslog.sso_access_epoch_barrier b ON b.issuer = o.issuer
                    WHERE o.issuer = :issuer AND o.subject = :subject
                      AND o.query_id = :queryId AND o.issuance_order = :issuanceOrder
                      AND NOT o.conflicted AND o.security_effects_eligible
                      AND NOT b.blocked AND b.current_epoch = o.state_epoch)
                """).param("issuer", observation.issuer()).param("subject", observation.subject())
                .param("queryId", observation.queryId()).param("issuanceOrder", observation.issuanceOrder())
                .query(Boolean.class).single();
    }

    /** Owning protected transaction commits before return, independent of any caller transaction. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T withCurrent(SsoAccessObservation observation, BooleanSupplier fresh,
            java.util.function.Predicate<SsoAccessObservation> currentFresh, java.util.function.Supplier<T> operation) {
        var current=lockCompatible(observation);
        BooleanSupplier eligible=()->fresh.getAsBoolean() && currentFresh.test(current);
        if(!eligible.getAsBoolean())throw new SsoStateUnavailableException();
        T result=operation.get();
        if(!eligible.getAsBoolean())throw new SsoStateUnavailableException();
        requireFreshAtCommit(eligible,SsoStateUnavailableException::new);
        return result;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 5)
    public <T> T withCurrentForWake(SsoAccessObservation observation, BooleanSupplier fresh,
            java.util.function.Predicate<SsoAccessObservation> currentFresh, java.util.function.Supplier<T> operation) {
        jdbc.sql("SELECT set_config('lock_timeout','400ms',true)").query(String.class).single();
        return withCurrent(observation,fresh,currentFresh,operation);
    }
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T withCurrentAll(java.util.List<SsoAccessObservation> observations,BooleanSupplier fresh,
            java.util.function.Predicate<SsoAccessObservation> currentFresh,java.util.function.Supplier<T> operation) {
        var locked=new java.util.ArrayList<SsoAccessObservation>(observations.size());
        for(var observation:observations.stream().distinct().sorted(java.util.Comparator.comparing(SsoAccessObservation::issuer)
                .thenComparing(value->value.subject().toString())).toList())locked.add(lockCompatible(observation));
        BooleanSupplier eligible=()->fresh.getAsBoolean() && locked.stream().allMatch(currentFresh);
        if(!eligible.getAsBoolean())throw new SsoStateUnavailableException();
        T result=operation.get();
        if(!eligible.getAsBoolean())throw new SsoStateUnavailableException();
        requireFreshAtCommit(eligible,SsoStateUnavailableException::new);
        return result;
    }
    private record LockedObservation(SsoAccessObservation observation,boolean securityEffectsEligible) { }
    private SsoAccessObservation lockCompatible(SsoAccessObservation captured) {
        var barrier=epochShared(captured.issuer());
        var locked=jdbc.sql("SELECT * FROM laslog.observed_sso_access WHERE issuer=:issuer AND subject=:subject FOR SHARE")
                .param("issuer",captured.issuer()).param("subject",captured.subject())
                .query((row,index)->new LockedObservation(map(row,index),row.getBoolean("security_effects_eligible"))).optional();
        if(barrier.blocked() || !captured.state().stateEpoch().equals(barrier.stateEpoch())
                || isRetired(captured.issuer(),captured.state().stateEpoch()) || captured.conflicted() || locked.isEmpty()
                || !locked.get().securityEffectsEligible())throw new SsoStateUnavailableException();
        var current=locked.get().observation();
        // A newer query may replace ordering evidence, never the captured state or proof lifetime.
        if(current.conflicted() || !current.state().equals(captured.state())
                || current.issuanceOrder() < captured.issuanceOrder()
                || (current.issuanceOrder() == captured.issuanceOrder() && !current.queryId().equals(captured.queryId())))
            throw new SsoStateUnavailableException();
        return current;
    }
    private SsoAccessGeneration epochShared(String issuer) {
        return jdbc.sql("SELECT * FROM laslog.sso_access_epoch_barrier WHERE issuer=:issuer FOR SHARE").param("issuer",issuer)
                .query((row,index)->new SsoAccessGeneration(issuer,row.getObject("generation",UUID.class),row.getString("current_epoch"),row.getBoolean("blocked")))
                .optional().orElseThrow(SsoStateUnavailableException::new);
    }

    @Transactional
    public SsoAccessObservation record(SsoAccessObservation incoming, SsoAccessGeneration initiated) {
        return recordChecked(incoming,initiated,()->true);
    }

    /** A delayed query/lock wait must roll back both observation and its security effects. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SsoAccessObservation record(SsoAccessObservation incoming,SsoAccessGeneration initiated,BooleanSupplier freshEvidence) {
        return recordChecked(incoming,initiated,freshEvidence);
    }

    private void requireFreshAtCommit(BooleanSupplier freshEvidence, java.util.function.Supplier<RuntimeException> expired) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void beforeCommit(boolean readOnly) {
                if (!freshEvidence.getAsBoolean()) throw expired.get();
            }
        });
    }

    private SsoAccessObservation recordChecked(SsoAccessObservation incoming,SsoAccessGeneration initiated,BooleanSupplier freshEvidence) {
        if (incoming.conflicted()) throw new IllegalArgumentException("Only verified query results may be recorded");
        if(!freshEvidence.getAsBoolean())throw new ExpiredSsoObservationException();
        boolean accepted=acceptsCurrentEpoch(incoming,initiated);
        if(!freshEvidence.getAsBoolean())throw new ExpiredSsoObservationException();
        SsoAccessObservation applied=accepted?recordWithinEpoch(incoming):conflicted(incoming);
        if(!freshEvidence.getAsBoolean())throw new ExpiredSsoObservationException();
        requireFreshAtCommit(freshEvidence,ExpiredSsoObservationException::new);
        return applied;
    }

    /** Separate committed ordering evidence after the expired effects transaction rolls back. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordExpiredWatermark(SsoAccessObservation incoming,SsoAccessGeneration initiated) {
        if(incoming.conflicted())throw new IllegalArgumentException("Only verified query results may be recorded");
        var current=epoch(incoming.issuer(),true);
        if(!correlated(current,initiated) || (current.blocked() && current.stateEpoch()!=null))return;
        if(current.stateEpoch()==null) {
            jdbc.sql("UPDATE laslog.sso_access_epoch_barrier SET current_epoch=:epoch,blocked=false WHERE issuer=:issuer")
                    .param("epoch",incoming.state().stateEpoch()).param("issuer",incoming.issuer()).update();
        } else if(!current.stateEpoch().equals(incoming.state().stateEpoch()))return;
        recordWithinEpoch(incoming,false);
    }

    private SsoAccessObservation recordWithinEpoch(SsoAccessObservation incoming) {
        return recordWithinEpoch(incoming,true);
    }
    private SsoAccessObservation recordWithinEpoch(SsoAccessObservation incoming,boolean securityEffectsEligible) {
        if (isDeleted(incoming) && incoming.state().reason() != SsoAccessState.Reason.ACCOUNT_DELETED) {
            jdbc.sql("UPDATE laslog.observed_sso_access SET conflicted = true "
                            + "WHERE issuer = :issuer AND subject = :subject")
                    .param("issuer", incoming.issuer()).param("subject", incoming.subject()).update();
            return conflicted(incoming);
        }
        int inserted = parameters(jdbc.sql("""
                INSERT INTO laslog.observed_sso_access
                    (issuer, subject, state_epoch, state_version, decision, reason, changed_at,
                      query_id, issuance_order, query_started_at, valid_until, conflicted, security_effects_eligible)
                VALUES (:issuer, :subject, :epoch, :version, :decision, :reason, :changedAt,
                         :queryId, :issuanceOrder, :startedAt, :validUntil, false, :effects)
                ON CONFLICT (issuer, subject) DO NOTHING
                """), incoming).param("effects",securityEffectsEligible).update();
        if (inserted != 0) {
            if (incoming.state().reason() == SsoAccessState.Reason.ACCOUNT_DELETED) rememberDeletion(incoming);
            return incoming;
        }
        SsoAccessObservation current = jdbc.sql("""
                SELECT * FROM laslog.observed_sso_access
                 WHERE issuer = :issuer AND subject = :subject FOR UPDATE
                """).param("issuer", incoming.issuer()).param("subject", incoming.subject()).query(this::map).single();
        if (incoming.state().version() < current.state().version()) return current;
        if (current.state().reason() == SsoAccessState.Reason.ACCOUNT_DELETED
                && incoming.state().reason() != SsoAccessState.Reason.ACCOUNT_DELETED) {
            return conflict(incoming);
        }
        if (incoming.state().version() == current.state().version()) {
            if (!Objects.equals(current.state(), incoming.state())) {
                return conflict(incoming);
            }
            if (current.conflicted() || incoming.issuanceOrder() <= current.issuanceOrder()) return current;
        }
        if (incoming.state().reason() == SsoAccessState.Reason.ACCOUNT_DELETED) rememberDeletion(incoming);
        parameters(jdbc.sql("""
                UPDATE laslog.observed_sso_access
                   SET state_version = :version, decision = :decision, reason = :reason, changed_at = :changedAt,
                       query_id = :queryId, issuance_order = :issuanceOrder, query_started_at = :startedAt,
                       valid_until = :validUntil, conflicted = false, security_effects_eligible = :effects
                 WHERE issuer = :issuer AND subject = :subject
                """), incoming).param("effects",securityEffectsEligible).update();
        return find(incoming.issuer(), incoming.subject()).orElseThrow();
    }

    /** Caller must supply the post-block request generation and independently expected recovery epoch. */
    @Transactional
    public SsoAccessObservation reconcileEpoch(SsoAccessObservation incoming, SsoAccessGeneration initiated,
            String expectedEpoch, BooleanSupplier freshEvidence) {
        if (incoming.conflicted()) throw new IllegalArgumentException("Only verified query results may be reconciled");
        SsoAccessGeneration current = epoch(incoming.issuer(), true);
        if (!freshEvidence.getAsBoolean() || !correlated(current, initiated) || !initiated.blocked() || !current.blocked()
                || current.stateEpoch() == null || current.stateEpoch().equals(incoming.state().stateEpoch())
                || !incoming.state().stateEpoch().equals(expectedEpoch)
                || isRetired(incoming.issuer(), incoming.state().stateEpoch())) {
            throw new SsoEpochBarrierException();
        }
        if (isDeleted(incoming) && incoming.state().reason() != SsoAccessState.Reason.ACCOUNT_DELETED) {
            throw new SsoEpochBarrierException();
        }

        jdbc.sql("""
                INSERT INTO laslog.sso_retired_access_epochs(issuer, state_epoch)
                VALUES (:issuer, :epoch) ON CONFLICT DO NOTHING
                """).param("issuer", incoming.issuer()).param("epoch", current.stateEpoch()).update();
        jdbc.sql("""
                UPDATE laslog.sso_access_epoch_barrier
                   SET current_epoch = :epoch, generation = :generation, blocked = false
                 WHERE issuer = :issuer
                """).param("epoch", incoming.state().stateEpoch()).param("generation", UUID.randomUUID())
                .param("issuer", incoming.issuer()).update();
        jdbc.sql("DELETE FROM laslog.observed_sso_access WHERE issuer = :issuer")
                .param("issuer", incoming.issuer()).update();

        SsoAccessObservation applied = recordWithinEpoch(incoming);
        if (!freshEvidence.getAsBoolean()) throw new SsoEpochBarrierException();
        requireFreshAtCommit(freshEvidence,SsoEpochBarrierException::new);
        return applied;
    }

    private boolean acceptsCurrentEpoch(SsoAccessObservation incoming, SsoAccessGeneration initiated) {
        SsoAccessGeneration current = epoch(incoming.issuer(), true);
        if (!correlated(current, initiated)) return false;
        if (current.stateEpoch() == null) {
            jdbc.sql("UPDATE laslog.sso_access_epoch_barrier SET current_epoch = :epoch, blocked = false "
                            + "WHERE issuer = :issuer")
                    .param("issuer", incoming.issuer()).param("epoch", incoming.state().stateEpoch()).update();
            return true;
        }
        if (!current.blocked() && current.stateEpoch().equals(incoming.state().stateEpoch())) return true;
        if (!current.blocked() && !isRetired(incoming.issuer(), incoming.state().stateEpoch())) {
            jdbc.sql("UPDATE laslog.sso_access_epoch_barrier SET blocked = true, generation = :generation "
                            + "WHERE issuer = :issuer")
                    .param("issuer", incoming.issuer()).param("generation", UUID.randomUUID()).update();
        }
        return false;
    }

    private boolean correlated(SsoAccessGeneration current, SsoAccessGeneration initiated) {
        return current.issuer().equals(initiated.issuer()) && current.generation().equals(initiated.generation());
    }

    private SsoAccessGeneration epoch(String issuer, boolean lock) {
        return jdbc.sql("SELECT * FROM laslog.sso_access_epoch_barrier WHERE issuer = :issuer"
                        + (lock ? " FOR UPDATE" : ""))
                .param("issuer", issuer).query((row, index) -> new SsoAccessGeneration(row.getString("issuer"),
                        row.getObject("generation", UUID.class), row.getString("current_epoch"),
                        row.getBoolean("blocked"))).single();
    }

    private boolean isRetired(String issuer, String epoch) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM laslog.sso_retired_access_epochs "
                        + "WHERE issuer = :issuer AND state_epoch = :epoch)")
                .param("issuer", issuer).param("epoch", epoch).query(Boolean.class).single();
    }

    private boolean isDeleted(SsoAccessObservation incoming) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM laslog.sso_deleted_principals "
                        + "WHERE issuer = :issuer AND subject = :subject)")
                .param("issuer", incoming.issuer()).param("subject", incoming.subject()).query(Boolean.class).single();
    }

    private void rememberDeletion(SsoAccessObservation incoming) {
        jdbc.sql("INSERT INTO laslog.sso_deleted_principals(issuer, subject) VALUES (:issuer, :subject) "
                        + "ON CONFLICT DO NOTHING")
                .param("issuer", incoming.issuer()).param("subject", incoming.subject()).update();
    }

    private SsoAccessObservation conflicted(SsoAccessObservation incoming) {
        return new SsoAccessObservation(incoming.issuer(), incoming.subject(), incoming.state(), incoming.queryId(),
                incoming.issuanceOrder(), incoming.queryStartedAt(), incoming.validUntil(), true);
    }

    private SsoAccessObservation conflict(SsoAccessObservation incoming) {
        jdbc.sql("""
                UPDATE laslog.observed_sso_access SET conflicted = true
                 WHERE issuer = :issuer AND subject = :subject
                """).param("issuer", incoming.issuer()).param("subject", incoming.subject()).update();
        return find(incoming.issuer(), incoming.subject()).orElseThrow();
    }

    private JdbcClient.StatementSpec parameters(JdbcClient.StatementSpec sql, SsoAccessObservation value) {
        return sql.param("issuer", value.issuer()).param("subject", value.subject())
                .param("epoch", value.state().stateEpoch()).param("version", value.state().version())
                .param("decision", value.state().decision().name())
                .param("reason", value.state().reason().name()).param("changedAt", utc(value.state().changedAt()))
                .param("queryId", value.queryId()).param("issuanceOrder", value.issuanceOrder())
                .param("startedAt", utc(value.queryStartedAt()))
                .param("validUntil", utc(value.validUntil()));
    }

    private SsoAccessObservation map(ResultSet row, int index) throws SQLException {
        OffsetDateTime changed = row.getObject("changed_at", OffsetDateTime.class);
        return new SsoAccessObservation(row.getString("issuer"), row.getObject("subject", UUID.class),
                new SsoAccessState(row.getString("state_epoch"), SsoAccessState.Decision.valueOf(row.getString("decision")),
                        SsoAccessState.Reason.valueOf(row.getString("reason")), row.getLong("state_version"),
                        changed == null ? null : changed.toInstant()),
                row.getObject("query_id", UUID.class), row.getLong("issuance_order"),
                row.getObject("query_started_at", OffsetDateTime.class).toInstant(),
                row.getObject("valid_until", OffsetDateTime.class).toInstant(), row.getBoolean("conflicted"));
    }

    private static OffsetDateTime utc(Instant at) { return at == null ? null : at.atOffset(ZoneOffset.UTC); }
}
