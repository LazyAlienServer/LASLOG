package org.las.log.platform.profile;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Profile presentation and narrow contact access. Identity and governance remain separately owned. */
public final class PlatformProfileService {
    public record View(UUID principalId,String displayName,String bio,Instant enteredAt,Instant updatedAt,String revision,
                       boolean hasAvatar,String qq,boolean qqRequired) {
        @Override public String toString(){return "OwnProfile[REDACTED]";}
    }
    public record Contact(String qq) {
        @Override public String toString(){return "MemberContact[REDACTED]";}
    }
    private static final String READ = "profile.self.read", UPDATE = "profile.self.update", MANAGE = "platform.membership.manage";
    private final Semaphore uploads = new Semaphore(4);
    private final Semaphore downloads = new Semaphore(8);
    private final java.util.Map<UUID,Integer> uploadsByPrincipal = new java.util.HashMap<>();
    private final ProfileMapper mapper;
    private final EntryMapper entry;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public PlatformProfileService(ProfileMapper mapper,EntryMapper entry,SsoAccessObservationService access,SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,Clock clock,String issuer,PlatformTransactionManager transactions) {
        this.mapper=mapper;this.entry=entry;this.access=access;this.sessions=sessions;this.passwords=passwords;this.clock=clock;this.issuer=issuer;
        auditTx=new TransactionTemplate(transactions);auditTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public View read(EntryActor actor){return own(actor,READ,ignored->view(ownRow(actor,false)));}

    public View update(EntryActor actor,String displayName,String bio,boolean confirmed,String ifMatch,String requestId) {
        try {
            if(!confirmed)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            String name=text(displayName,64,false);String about=text(bio,500,true);
            return own(actor,UPDATE,ignored->{
                var row=editable(actor,ifMatch);
                if(Objects.equals(row.displayName(),name) && Objects.equals(row.bio(),about))return view(row);
                Instant now=now();require(mapper.update(row.id(),row.revision(),name,about,now));
                audit(actor,row.id(),requestId,"PROFILE_SELF_UPDATE","SUCCEEDED","PROFILE_UPDATED",now);
                return view(ownRow(actor,false));
            });
        } catch(ApiException denied){failure(actor,requestId,"DENIED",denied.code().name());throw denied;}
        catch(SecurityStateException ended){failure(actor,requestId,"DENIED","SESSION_EXPIRED");throw ended;}
        catch(SsoStateUnavailableException unavailable){failure(actor,requestId,"UNAVAILABLE","SSO_STATE_UNAVAILABLE");throw unavailable;}
        catch(RuntimeException unavailable){failure(actor,requestId,"UNAVAILABLE","AUTHORIZATION_STATE_UNAVAILABLE");throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    public View updateContact(EntryActor actor,String qq,boolean confirmed,String ifMatch,String requestId) {
        if(!confirmed)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        QqNumber.checked(qq);
        return own(actor,UPDATE,ignored->{
            var row=editable(actor,ifMatch);
            String previous=mapper.contact(row.id());
            if(Objects.equals(previous,qq))return view(row);
            if(row.member() && qq==null)throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            require(qq==null?mapper.deleteContact(row.id()):mapper.putContact(row.id(),qq));
            return changed(actor,row,"PROFILE_CONTACT_UPDATED",requestId);
        });
    }

    public View upload(EntryActor actor,InputStream input,int size,String ifMatch,String requestId) {
        UUID id=own(actor,UPDATE,ignored->{
            var row=ownRow(actor,false);new ResourceVersion(row.revision()).requireIfMatch(ifMatch);return row.id();
        });
        if(size<1)throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        if(size>ProfileAvatar.MAX_INPUT)throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        acquireUpload(id);
        try {
            byte[] image=ProfileAvatar.receive(input,size);
            return own(actor,UPDATE,ignored->{
                var row=editable(actor,ifMatch);
                if(!row.id().equals(id))throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                require(mapper.putAvatar(id,image));
                return changed(actor,row,"PROFILE_AVATAR_REPLACED",requestId);
            });
        } finally {releaseUpload(id);}
    }

    public View clearAvatar(EntryActor actor,boolean confirmed,String ifMatch,String requestId) {
        if(!confirmed)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return own(actor,UPDATE,ignored->{
            var row=editable(actor,ifMatch);
            int deleted=mapper.deleteAvatar(row.id());
            if(deleted==0)return view(row);
            require(deleted);
            return changed(actor,row,"PROFILE_AVATAR_CLEARED",requestId);
        });
    }

    public java.util.Map<String,Object> presentation(EntryActor actor,UUID id) {
        return across(actor,id,READ,(viewer,target)->{
            var data=new java.util.LinkedHashMap<String,Object>(3);
            data.put("hasAvatar",mapper.hasAvatar(id));
            if(viewer.member() || viewer.id().equals(id)) {
                var display=mapper.presentation(id);
                if(display==null)throw unavailable();
                data.put("displayName",display.displayName());data.put("bio",display.bio());
            }
            return data;
        });
    }

    public byte[] ownAvatar(EntryActor actor) {
        return own(actor,READ,viewer->avatar(viewer.id()));
    }
    public byte[] otherAvatar(EntryActor actor,UUID id) {
        return across(actor,id,READ,(viewer,target)->avatar(id));
    }
    public <T>T download(Supplier<T> work) {
        if(!downloads.tryAcquire())throw new ApiException(ApiErrorCode.FILE_TRANSFER_BUSY);
        try{return work.get();}finally{downloads.release();}
    }

    public Contact memberContact(EntryActor actor,UUID id,String reason,boolean confirmed,String requestId) {
        if(!confirmed || text(reason,512,false)==null)throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return across(actor,id,MANAGE,(viewer,target)->{
            // The user supplies a deliberate justification; only its fixed purpose is persisted,
            // so even a number pasted into the reason cannot enter audit evidence.
            String qq=mapper.contact(target.id());
            audit(actor,target.id(),requestId,"MEMBER_CONTACT_READ","SUCCEEDED","MEMBER_CONTACT",now());
            return new Contact(qq);
        });
    }

    private <T>T across(EntryActor actor,UUID id,String capability,
            java.util.function.BiFunction<ProfileMapper.Target,ProfileMapper.Target,T> work) {
        boolean management=MANAGE.equals(capability);
        try {
            var observed=observe(actor);
            // First authorize the viewer, without consulting an arbitrary target at SSO.
            var selected=guarded(actor,observed,List.of(observed),capability,viewer->target(id,management));
            var subject=selected.subject();
            var targetObservation=subject.equals(actor.subject())?observed:access.current(subject);
            if(!issuer.equals(targetObservation.issuer()) || !allowed(targetObservation))throw unavailable();
            var proofs=targetObservation==observed?List.of(observed):List.of(observed,targetObservation);
            return guarded(actor,observed,proofs,capability,viewer->{
                var target=target(id,management);
                if(!subject.equals(target.subject()))throw unavailable();
                return work.apply(viewer,target);
            });
        } catch(ApiException failure) {
            if(failure.code()==ApiErrorCode.SSO_ACCESS_DENIED || failure.code()==ApiErrorCode.PLATFORM_ACCESS_SUSPENDED
                    || (!management && (failure.code()==ApiErrorCode.ACCESS_DENIED || failure.code()==ApiErrorCode.SESSION_EXPIRED
                    || failure.code()==ApiErrorCode.AUTHENTICATION_REQUIRED)))throw unavailable();
            throw failure;
        } catch(SecurityStateException failure) {
            if(!management)throw unavailable();
            throw failure;
        } catch(SsoStateUnavailableException failure) {
            // Do not give an otherwise authorized caller a distinct target-existence oracle.
            throw unavailable();
        } catch(org.springframework.dao.DataAccessException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private ProfileMapper.Target target(UUID id,boolean management) {
        var target=mapper.target(id);
        if(target==null || !issuer.equals(target.issuer()) || (management && !target.member()))throw unavailable();
        return target;
    }

    private <T>T own(EntryActor actor,String capability,Function<ProfileMapper.Target,T> work) {
        try {
            var observed=observe(actor);
            return guarded(actor,observed,List.of(observed),capability,work);
        } catch(org.springframework.dao.DataAccessException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
    private SsoAccessObservation observe(EntryActor actor) {
        if(!issuer.equals(actor.issuer()))throw new SsoStateUnavailableException();
        var observed=access.current(actor.subject());
        if(!issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();
        if(!allowed(observed))throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return observed;
    }
    private <T>T guarded(EntryActor actor,SsoAccessObservation observed,List<SsoAccessObservation> proofs,
                          String capability,Function<ProfileMapper.Target,T> work) {
        return access.withCurrentAll(proofs,()->sessions.withCurrentLogin(actor.login(),login->{
            if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            Supplier<T> authorized=()->{
                if(!entry.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                var principal=entry.findPrincipal(actor.issuer(),actor.subject());
                var profile=principal==null?null:entry.profile(principal.id());
                if(principal!=null && mapper.suppressed(principal.id()))throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                PlatformAuthority.require(capability,principal,profile,MANAGE.equals(capability) && principal!=null && entry.activeAdministrator(principal.id()));
                return work.apply(new ProfileMapper.Target(principal.id(),principal.issuer(),principal.subject(),profile.member()));
            };
            return MANAGE.equals(capability)?passwords.withRecent(actor.login(),authorized):authorized.get();
        }));
    }
    private static boolean allowed(SsoAccessObservation row){return row.state().decision()==SsoAccessState.Decision.ALLOWED;}
    private static ApiException unavailable(){return new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);}
    private byte[] avatar(UUID id){var image=mapper.avatar(id);if(image==null)throw unavailable();return image.png();}
    private ProfileMapper.Row ownRow(EntryActor actor,boolean lock) {
        var row=lock?mapper.lockOwn(actor.issuer(),actor.subject()):mapper.own(actor.issuer(),actor.subject());
        if(row==null)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return row;
    }
    private ProfileMapper.Row editable(EntryActor actor,String ifMatch) {
        var row=ownRow(actor,true);new ResourceVersion(row.revision()).requireIfMatch(ifMatch);
        if(row.revision()==Long.MAX_VALUE)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return row;
    }
    private View changed(EntryActor actor,ProfileMapper.Row row,String action,String requestId) {
        Instant now=now();require(mapper.touch(row.id(),row.revision(),now));
        audit(actor,row.id(),requestId,action,"SUCCEEDED",action,now);
        return view(ownRow(actor,false));
    }
    private View view(ProfileMapper.Row row) {
        return new View(row.id(),row.displayName(),row.bio(),row.enteredAt(),row.updatedAt(),Long.toString(row.revision()),
                mapper.hasAvatar(row.id()),mapper.contact(row.id()),row.member());
    }
    private void acquireUpload(UUID id) {
        synchronized(uploadsByPrincipal) {
            int active=uploadsByPrincipal.getOrDefault(id,0);
            if(active>=2 || !uploads.tryAcquire())throw new ApiException(ApiErrorCode.FILE_TRANSFER_BUSY);
            uploadsByPrincipal.put(id,active+1);
        }
    }
    private void releaseUpload(UUID id) {
        synchronized(uploadsByPrincipal) {
            int active=uploadsByPrincipal.get(id);
            if(active==1)uploadsByPrincipal.remove(id);else uploadsByPrincipal.put(id,active-1);
            uploads.release();
        }
    }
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
    private void audit(EntryActor actor,UUID profile,String requestId,String action,String outcome,String reason,Instant time) {
        require(entry.audit(new EntryMapper.Audit(BusinessIds.at(time),actor.issuer(),actor.subject(),action,profile,outcome,reason,
                null,null,requestId,time,time.plusSeconds(90*86400L))));
    }
    private void failure(EntryActor actor,String requestId,String outcome,String reason) {
        try{auditTx.execute(status->{audit(actor,null,requestId,"PROFILE_SELF_UPDATE",outcome,reason,now());return null;});}
        catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    private Instant now(){return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    private static void require(int count){if(count!=1)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
