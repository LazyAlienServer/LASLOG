package org.las.log.platform.profile;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Own presentation text only. Verified identity, entry and restrictions are never edited by this service. */
public final class PlatformProfileService {
    public record View(UUID principalId,String displayName,String bio,Instant enteredAt,Instant updatedAt,String revision) {
        @Override public String toString(){return "OwnProfile[personal text REDACTED]";}
    }
    private final ProfileMapper mapper;
    private final EntryMapper entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public PlatformProfileService(ProfileMapper mapper,EntryMapper entry,SsoAccessObservationService access,SessionTokenCustody sessions,
            Clock clock,String issuer,PlatformTransactionManager transactions) {
        this.mapper=mapper;this.entry=entry;this.access=access;this.sessions=sessions;this.clock=clock;this.issuer=issuer;
        auditTx=new TransactionTemplate(transactions);auditTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public View read(EntryActor actor){return protectedWork(actor,"profile.self.read",()->view(checked(mapper.own(actor.issuer(),actor.subject()))));}

    public View update(EntryActor actor,String displayName,String bio,boolean confirmed,String ifMatch,String requestId) {
        try {
            if(!confirmed)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            String name=text(displayName,64,false);String about=text(bio,500,true);
            return protectedWork(actor,"profile.self.update",()->{
                var row=checked(mapper.lockOwn(actor.issuer(),actor.subject()));new ResourceVersion(row.revision()).requireIfMatch(ifMatch);
                if(Objects.equals(row.displayName(),name) && Objects.equals(row.bio(),about))return view(row);
                if(row.revision()==Long.MAX_VALUE)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                Instant now=now();require(mapper.update(row.id(),row.revision(),name,about,now));
                audit(actor,row.id(),requestId,"SUCCEEDED","PROFILE_UPDATED",now);
                return view(checked(mapper.own(actor.issuer(),actor.subject())));
            });
        } catch(ApiException denied){failure(actor,requestId,"DENIED",denied.code().name());throw denied;}
        catch(SecurityStateException ended){failure(actor,requestId,"DENIED","SESSION_EXPIRED");throw ended;}
        catch(SsoStateUnavailableException unavailable){failure(actor,requestId,"UNAVAILABLE","SSO_STATE_UNAVAILABLE");throw unavailable;}
        catch(RuntimeException unavailable){failure(actor,requestId,"UNAVAILABLE","AUTHORIZATION_STATE_UNAVAILABLE");throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    private <T>T protectedWork(EntryActor actor,String capability,Supplier<T> work) {
        var observed=access.current(actor.subject());
        if(!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();
        if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(observed,()->sessions.withCurrentLogin(actor.login(),login->{
            if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!entry.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var principal=entry.findPrincipal(actor.issuer(),actor.subject());
            org.las.log.authorization.PlatformAuthority.require(capability,principal,principal==null?null:entry.profile(principal.id()),false);
            return work.get();
        }));
    }
    private static ProfileMapper.Row checked(ProfileMapper.Row row) {
        if(row==null)throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if(row.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if(row.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        return row;
    }
    private static View view(ProfileMapper.Row row){return new View(row.id(),row.displayName(),row.bio(),row.enteredAt(),row.updatedAt(),Long.toString(row.revision()));}
    static String text(String value,int maximum,boolean multiline) {
        if(value==null)return null;
        // Bound processing before trimming, while allowing boundary whitespace around a valid bounded field.
        if(value.length()>4096)throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)) {
                if(i+1>=value.length() || !Character.isLowSurrogate(value.charAt(++i)))throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            } else if(Character.isLowSurrogate(c))throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        if(multiline)value=value.replace("\r\n","\n").replace('\r','\n');
        if(value.codePoints().anyMatch(cp->Character.isISOControl(cp) && !(multiline && cp=='\n')))throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        int first=0,last=value.length();
        while(first<last){int cp=value.codePointAt(first);if(!Character.isWhitespace(cp)&&!Character.isSpaceChar(cp))break;first+=Character.charCount(cp);}
        while(last>first){int cp=value.codePointBefore(last);if(!Character.isWhitespace(cp)&&!Character.isSpaceChar(cp))break;last-=Character.charCount(cp);}
        value=value.substring(first,last);
        if(value.codePointCount(0,value.length())>maximum)throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value.isEmpty()?null:value;
    }
    private void audit(EntryActor actor,UUID profile,String requestId,String outcome,String reason,Instant time) {
        require(entry.audit(new EntryMapper.Audit(BusinessIds.at(time),actor.issuer(),actor.subject(),"PROFILE_SELF_UPDATE",profile,outcome,reason,
                null,null,requestId,time,time.plusSeconds(90*86400L))));
    }
    private void failure(EntryActor actor,String requestId,String outcome,String reason) {
        try{auditTx.execute(status->{audit(actor,null,requestId,outcome,reason,now());return null;});}
        catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    private Instant now(){return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    private static void require(int count){if(count!=1)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
