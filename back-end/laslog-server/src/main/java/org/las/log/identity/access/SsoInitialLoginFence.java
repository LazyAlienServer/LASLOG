package org.las.log.identity.access;

import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.identity.session.InitialLoginFence;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Serialize initial callback acceptance before custody's marker/sid/login locks. */
public final class SsoInitialLoginFence implements InitialLoginFence {
    private final JdbcClient jdbc;
    private final JdbcSsoAccessObservationRepository observations;
    private final TransactionTemplate tx;
    public SsoInitialLoginFence(JdbcClient jdbc,JdbcSsoAccessObservationRepository observations,PlatformTransactionManager transactions) {
        this.jdbc=jdbc;this.observations=observations;tx=new TransactionTemplate(transactions);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    @Override public Checkpoint capture(String issuer) {
        observations.generation(issuer);
        return tx.execute(status->{var barrier=barrier(issuer);if(barrier.blocked() && barrier.stateEpoch()!=null)throw new SecurityStateException();
            jdbc.sql("INSERT INTO laslog.sso_login_security_revisions(issuer) VALUES(:issuer) ON CONFLICT DO NOTHING").param("issuer",issuer).update();
            return new Checkpoint(issuer,barrier.generation(),revision(issuer));});
    }
    @Override public <T>T accept(Checkpoint checkpoint,String issuer,UUID subject,Supplier<T> operation) {
        if(checkpoint==null || subject==null || !issuer.equals(checkpoint.issuer()))throw new SecurityStateException();
        return tx.execute(status->{var barrier=barrier(issuer);long revision=revision(issuer);
            if((barrier.blocked() && barrier.stateEpoch()!=null) || !checkpoint.generation().equals(barrier.generation())
                    || checkpoint.securityRevision()<0 || checkpoint.securityRevision()>revision)throw new SecurityStateException();
            boolean refused=jdbc.sql("SELECT EXISTS(SELECT 1 FROM laslog.sso_login_subject_fences WHERE issuer=:issuer AND subject=:subject AND (blocked OR invalidated_revision>:revision)) OR EXISTS(SELECT 1 FROM laslog.sso_deleted_principals WHERE issuer=:issuer AND subject=:subject)")
                    .param("issuer",issuer).param("subject",subject).param("revision",checkpoint.securityRevision()).query(Boolean.class).single();
            if(refused)throw new SecurityStateException();return operation.get();});
    }
    private SsoAccessGeneration barrier(String issuer) {
        return jdbc.sql("SELECT * FROM laslog.sso_access_epoch_barrier WHERE issuer=:issuer FOR SHARE").param("issuer",issuer)
                .query((row,index)->new SsoAccessGeneration(issuer,row.getObject("generation",UUID.class),row.getString("current_epoch"),row.getBoolean("blocked")))
                .optional().orElseThrow(SecurityStateException::new);
    }
    private long revision(String issuer){return jdbc.sql("SELECT revision FROM laslog.sso_login_security_revisions WHERE issuer=:issuer FOR SHARE")
            .param("issuer",issuer).query(Long.class).optional().orElseThrow(SecurityStateException::new);}
}
