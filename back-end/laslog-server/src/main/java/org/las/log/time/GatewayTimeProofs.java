package org.las.log.time;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Locks the durable process fence only for proof-dependent work, not native owner or gameplay state. */
public final class GatewayTimeProofs {
    private final TimeAuthority time;
    private final TimeProofMapper mapper;
    private final TransactionTemplate tx;
    public GatewayTimeProofs(TimeAuthority time,TimeProofMapper mapper,PlatformTransactionManager transactions){
        this.time=time;this.mapper=mapper;this.tx=new TransactionTemplate(transactions);
    }
    public void start(){tx.execute(status->{time.instant();if(mapper.activate(time.generation())!=1)unavailable();return null;});}
    public void before(Instant deadline){time.before(deadline);}
    public Instant safetyTime(){return time.safetyClock().instant();}
    public UUID generation(){return time.generation();}
    public void current(){time.instant();if(!time.generation().equals(mapper.current()))unavailable();}
    public void attempt(UUID id){current();if(!mapper.attempt(id,time.generation()))throw new ApiException(ApiErrorCode.ATTEMPT_EXPIRED);}
    public void challenge(UUID id){current();if(!mapper.challenge(id,time.generation()))throw new ApiException(ApiErrorCode.CHALLENGE_EXPIRED);}
    public void admission(UUID id){current();if(!mapper.admission(id,time.generation()))throw new ApiException(ApiErrorCode.ADMISSION_NO_LONGER_VALID);}
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
