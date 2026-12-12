package org.las.log.identity.session.sdk;

import org.las.log.identity.session.TokenRevocationCustody;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** Explicit bounded tick, no scheduler/remote side effects enabled by foundation runtime. */
public final class CustodyRevocationWorker {
    private final TokenRevocationCustody custody;
    private final ClientRegistrationRepository registrations;
    private final BoundedTokenRevocationClient http;
    public CustodyRevocationWorker(TokenRevocationCustody custody,ClientRegistrationRepository registrations,BoundedTokenRevocationClient http){
        this.custody=custody;this.registrations=registrations;this.http=http;
    }
    public boolean runOne(){
        custody.materialize(id->CustodyRevocationTaskSink.reference(registrations.findByRegistrationId(id)));
        var claim=custody.claim();
        if(claim.isEmpty()) {
            custody.cleanup(); // reconcile crash-exhausted tasks and expired receipts even when HTTP is idle
            return false;
        }
        var task=claim.get();
        var registration=registrations.findByRegistrationId(task.registrationId());
        BoundedTokenRevocationClient.Result result;
        if(registration==null || !task.issuer().equals(registration.getProviderDetails().getIssuerUri())
                || !task.clientId().equals(registration.getClientId())){
            result=new BoundedTokenRevocationClient.Result(TokenRevocationCustody.Outcome.RETRY,"CONFIG_UNAVAILABLE");
        }else{
            try{result=http.revoke(registration,task.tokenHint(),custody.token(task));}
            catch(RuntimeException failure){result=new BoundedTokenRevocationClient.Result(TokenRevocationCustody.Outcome.RETRY,"TOKEN_UNAVAILABLE");}
        }
        boolean committed=custody.record(task,result.outcome(),result.code());
        if(committed)custody.cleanup();
        return committed;
    }
}
