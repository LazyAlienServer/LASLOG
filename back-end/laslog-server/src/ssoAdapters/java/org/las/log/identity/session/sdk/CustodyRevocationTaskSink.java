package org.las.log.identity.session.sdk;

import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.TokenRevocationCustody;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

public final class CustodyRevocationTaskSink implements LasSsoRevocationTaskSink {
    private final TokenRevocationCustody custody;
    private final ClientRegistrationRepository registrations;
    public CustodyRevocationTaskSink(TokenRevocationCustody custody,ClientRegistrationRepository registrations){
        this.custody=custody;this.registrations=registrations;
    }
    @Override public void submit(ClientRegistration registration,String token,String hint){
        var current=registrations.findByRegistrationId(registration.getRegistrationId());
        if(current==null || !current.equals(registration)) throw new SecurityStateException();
        custody.accept(reference(current),hint,token);
    }
    static TokenRevocationCustody.Registration reference(ClientRegistration registration){
        if(registration==null) throw new SecurityStateException();
        return new TokenRevocationCustody.Registration(registration.getRegistrationId(),
                registration.getProviderDetails().getIssuerUri(),registration.getClientId());
    }
}
