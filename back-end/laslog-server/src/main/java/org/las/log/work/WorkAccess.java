package org.las.log.work;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;

/** Owns short, current-identity transactions, never file I/O. */
public final class WorkAccess {
    public record Context(EntryActor actor,Facts caller,TimeAuthority.Proof proof,Instant deadline) { }
    private final EntryMapper entry;private final AuthorizationFactsMapper facts;private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;private final TimeAuthority time;private final String issuer;
    public WorkAccess(EntryMapper entry,AuthorizationFactsMapper facts,SessionTokenCustody sessions,SsoAccessObservationService access,TimeAuthority time,String issuer){this.entry=entry;this.facts=facts;this.sessions=sessions;this.access=access;this.time=time;this.issuer=issuer;}
    public <T>T withCaller(EntryActor actor,List<SsoAccessObservation> additional,Function<Context,T> operation){
        var observed=access.current(actor.subject());
        if(!issuer.equals(actor.issuer())||!issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();
        if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var observations=new ArrayList<SsoAccessObservation>();observations.add(observed);observations.addAll(List.copyOf(additional));
        return access.withCurrentAll(observations,()->sessions.withCurrentLogin(actor.login(),login->{
            if(!issuer.equals(login.issuer())||!actor.subject().equals(login.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!entry.shareGate())unavailable();
            Facts initial=facts.own(issuer,actor.subject());usable(initial);
            var ids=new TreeSet<UUID>();ids.add(initial.id());
            for(var other:observations){var known=facts.own(issuer,other.subject());if(known!=null)ids.add(known.id());}
            if(facts.shareProfiles(List.copyOf(ids)).size()!=ids.size())unavailable();
            Facts caller=facts.own(issuer,actor.subject());usable(caller);
            Instant deadline=observations.stream().map(SsoAccessObservation::validUntil).min(Comparator.naturalOrder()).orElseThrow();
            if(login.idleExpiresAt().isBefore(deadline))deadline=login.idleExpiresAt();if(login.absoluteExpiresAt().isBefore(deadline))deadline=login.absoluteExpiresAt();
            T result=operation.apply(new Context(actor,caller,time.proof(),deadline));
            Facts current=facts.own(issuer,actor.subject());usable(current);if(!caller.equals(current))throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            time.before(deadline);return result;
        }));
    }
    public SsoAccessObservation observe(UUID principal){var target=facts.target(principal);if(target==null||!issuer.equals(target.issuer()))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);return access.current(target.subject());}
    public static void member(Context c){if(!c.caller().member())throw new ApiException(ApiErrorCode.ACCESS_DENIED);}
    public static boolean platform(Context c){return c.caller().member()&&c.caller().administrator();}
    private static void usable(Facts row){if(row==null||!row.entered())throw new ApiException(ApiErrorCode.ACCESS_DENIED);if(row.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);if(row.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);}
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
