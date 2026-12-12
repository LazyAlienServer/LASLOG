package org.las.log.authorization;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.visitor.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Current source/path explanation. Output is neither a permission token nor a complete command preview. */
public final class AuthorizationExplanationService {
    public record CapabilityView(String key,String source,String scopeType,boolean visitorGrantable,boolean delegable,String path,
                                 boolean implemented,boolean ownerAvailable,List<String> requiredCapabilities,List<String> remainingChecks) { }
    public record Catalog(int protocolVersion,String catalogRevision,List<CapabilityView> capabilities) { }
    public record Explanation(int protocolVersion,String catalogRevision,String capability,String evaluatedPath,String decision,String reason,List<String> sources,
                              String scopeType,UUID scopeId,List<AuthorizationDependency> dependencies,Instant recheckAt,List<String> remainingChecks) { }
    private final AuthorizationFactsMapper facts;private final EntryMapper entry;private final VisitorResourceRegistry resources;
    private final VisitorAssignmentService visitors;private final SsoAccessObservationService access;private final SessionTokenCustody sessions;
    private final String issuer;private final Clock clock;private final TransactionTemplate auditTx;
    private final DomainAuthorityRegistry domains;
    private boolean legacyRoutesAvailable;
    public void legacyRoutesAvailable(boolean available){legacyRoutesAvailable=available;}
    private boolean platformConnectionsAvailable;
    public void platformConnectionsAvailable(boolean available){platformConnectionsAvailable=available;}
    private boolean networkSourceAvailable;
    public void networkSourceAvailable(boolean available){networkSourceAvailable=available;}
    public AuthorizationExplanationService(AuthorizationFactsMapper facts,EntryMapper entry,VisitorResourceRegistry resources,VisitorAssignmentService visitors,
            SsoAccessObservationService access,SessionTokenCustody sessions,String issuer,Clock clock,PlatformTransactionManager transactions){
        this(facts,entry,resources,visitors,access,sessions,issuer,clock,transactions,new DomainAuthorityRegistry(List.of()));
    }
    public AuthorizationExplanationService(AuthorizationFactsMapper facts,EntryMapper entry,VisitorResourceRegistry resources,VisitorAssignmentService visitors,
            SsoAccessObservationService access,SessionTokenCustody sessions,String issuer,Clock clock,PlatformTransactionManager transactions,DomainAuthorityRegistry domains){
        this.facts=facts;this.entry=entry;this.resources=resources;this.visitors=visitors;this.access=access;this.sessions=sessions;this.issuer=issuer;this.clock=clock;
        auditTx=new TransactionTemplate(transactions);auditTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.domains=domains;
    }
    public Catalog catalog(EntryActor actor){return safe(()->browser(actor,List.of(),false,context->new Catalog(CapabilityCatalog.PROTOCOL_VERSION,CapabilityCatalog.REVISION,CapabilityCatalog.definitions().stream().map(definition->
        new CapabilityView(definition.key(),definition.source().name(),definition.scopeType().name(),definition.visitorGrantable(),definition.delegable(),definition.path().name(),
            definition.implemented(),available(definition),definition.requiredCapabilities(),definition.remainingChecks())).toList())));}
    public Explanation own(EntryActor actor,AuthorizationRequest request,String requestId){validate(request);return safe(()->browser(actor,List.of(),false,context->evaluate(context,context.caller(),request,null,requestId)));}
    public Explanation other(EntryActor actor,UUID principal,AuthorizationRequest request,String requestId){
        try{validate(request);browser(actor,List.of(),true,context->null);var target=facts.target(principal);
            if(target==null || !target.entered() || !issuer.equals(target.issuer()))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            var observed=access.current(target.subject());return browser(actor,List.of(observed),true,principal,context->{
                var current=facts.target(principal);if(current==null || !current.entered() || !current.issuer().equals(target.issuer()) || !current.subject().equals(target.subject()))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                return evaluate(context,current,request,observed,requestId);
            });
        }catch(ApiException denied){failure(actor,principal,requestId,"DENIED",denied.code().name());throw denied;}
        catch(RuntimeException unavailable){failure(actor,principal,requestId,"UNAVAILABLE",unavailable instanceof SsoStateUnavailableException?"SSO_STATE_UNAVAILABLE":"AUTHORIZATION_STATE_UNAVAILABLE");
            if(unavailable instanceof SsoStateUnavailableException || unavailable instanceof SecurityStateException)throw unavailable;throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    private record Context(EntryActor actor,Facts caller,Instant deadline) { }
    private <T>T browser(EntryActor actor,List<SsoAccessObservation> extra,boolean administrator,Function<Context,T> work){
        return browser(actor,extra,administrator,null,work);
    }
    private <T>T browser(EntryActor actor,List<SsoAccessObservation> extra,boolean administrator,UUID otherProfile,Function<Context,T> work){
        var observed=access.current(actor.subject());if(!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();
        if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var evidence=new ArrayList<>(extra);evidence.add(observed);
        return access.withCurrentAll(evidence,()->sessions.withCurrentLogin(actor.login(),login->{
            if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!entry.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var caller=facts.own(actor.issuer(),actor.subject());requireCaller(caller,administrator);
            var ids=otherProfile==null || otherProfile.equals(caller.id())?List.of(caller.id()):List.of(caller.id(),otherProfile);
            facts.shareProfiles(ids);
            caller=administrator?facts.ownWithReadiness(actor.issuer(),actor.subject()):facts.own(actor.issuer(),actor.subject());requireCaller(caller,administrator);
            if(administrator)PeopleAdmission.requireCaller(Boolean.TRUE.equals(caller.ready()));
            Instant deadline=min(login.idleExpiresAt(),login.absoluteExpiresAt());for(var row:evidence)deadline=min(deadline,row.validUntil());
            T result=work.apply(new Context(actor,caller,deadline));if(!now().isBefore(deadline))throw new SsoStateUnavailableException();return result;
        }));
    }
    private void requireCaller(Facts caller,boolean administrator){
        if(caller==null || !caller.entered())throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if(caller.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if(caller.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if(!PlatformAuthority.candidate(CapabilityCatalog.require(administrator?"platform.authorization.explain":"authorization.self.explain"),true,false,false,caller.member(),caller.administrator()))throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }
    private Explanation evaluate(Context context,Facts subject,AuthorizationRequest request,SsoAccessObservation target,String requestId){
        var definition=CapabilityCatalog.require(request.capability());String decision="DENIED",reason="MISSING_PLATFORM_ADMINISTRATOR";String scopeType=null;UUID scopeId=null;
        var dependencies=new ArrayList<AuthorizationDependency>();dependencies.add(new AuthorizationDependency("PLATFORM",Long.toString(facts.platformRevision())));dependencies.add(new AuthorizationDependency("PROFILE",Long.toString(subject.revision())));
        Instant deadline=context.deadline();VisitorAssignmentService.AuthorityProof proof=null;DomainAuthority.Proof domainProof=null;var sources=new ArrayList<String>();
        if(subject.terminal() || subject.suspended() || (target!=null && target.state().decision()!=SsoAccessState.Decision.ALLOWED))reason="SUBJECT_RESTRICTED";
        else if(!definition.implemented()){decision="UNAVAILABLE";reason="IMPLEMENTATION_UNAVAILABLE";}
        else if(definition.key().equals("minecraft.authentication_route.change") && !available(definition)){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}
        else if(definition.key().equals("platform.minecraft_connection.manage") && !available(definition)){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}
        else if(definition.key().equals("platform.minecraft_source.investigate") && !available(definition)){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}
        else if(definition.path()==CapabilityCatalog.Path.SELF && request.resourceId()!=null && !request.resourceId().equals(subject.id()))reason="OWNER_MISMATCH";
        else if(DomainAuthorityRegistry.owned(definition.path())){
            if(!domains.available(definition.key())){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}
            else {domainProof=domains.owner(definition.key()).resolve(subject,request);if(domainProof.candidate()){
                if(!definition.scopeType().name().equals(domainProof.scopeType()) || ((definition.scopeType()==CapabilityCatalog.Scope.SERVER||definition.scopeType()==CapabilityCatalog.Scope.PROJECT||definition.scopeType()==CapabilityCatalog.Scope.WORK) && !Objects.equals(request.resourceId(),domainProof.scopeId()))
                     || !(domainProof.source().equals(definition.source().name()) || (Set.of(CapabilityCatalog.Path.SERVER_ADMIN,CapabilityCatalog.Path.PROJECT_ADMIN,CapabilityCatalog.Path.PROJECT_READ,CapabilityCatalog.Path.PROJECT_OWNER,CapabilityCatalog.Path.PROJECT_WORK,CapabilityCatalog.Path.WORK_OWNER).contains(definition.path()) && domainProof.source().equals("SYSTEM_ROLE")) || (definition.path()==CapabilityCatalog.Path.SERVER_APPLICATION && domainProof.source().equals("VISITOR_ASSIGNMENT"))))throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                decision="CANDIDATE";reason="AUTHORITY_PRESENT";scopeType=domainProof.scopeType();scopeId=domainProof.scopeId();sources.add(domainProof.source());dependencies.addAll(domainProof.dependencies());deadline=min(deadline,domainProof.until());
            }else reason=definition.path()==CapabilityCatalog.Path.SERVER_CREATE?"MISSING_PLATFORM_ADMINISTRATOR":"RESOURCE_ACCESS_NOT_ESTABLISHED";}
        }
        else if(definition.path()==CapabilityCatalog.Path.VISITOR){
            if(!available(definition)){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}
            else {
                try {proof=visitors.authorityProof(subject.id(),VisitorCapability.ScopeType.valueOf(request.resourceType()),request.resourceId(),definition.key());
                    if(proof.candidate()){decision="CANDIDATE";reason="AUTHORITY_PRESENT";scopeType=proof.resource().scope().type().name();scopeId=proof.resource().scope().id();
                        dependencies.add(new AuthorizationDependency("RESOURCE",proof.resource().revision()));dependencies.add(new AuthorizationDependency("SCOPE",proof.resource().scope().revision()));deadline=min(deadline,proof.supportUntil());sources.add(definition.source().name());}
                    else reason="RESOURCE_ACCESS_NOT_ESTABLISHED";
                }catch(ApiException unavailable){if(unavailable.code()==ApiErrorCode.RESOURCE_NOT_FOUND){reason="RESOURCE_ACCESS_NOT_ESTABLISHED";}
                    else if(unavailable.code()==ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE){decision="UNAVAILABLE";reason="RESOURCE_DOMAIN_UNAVAILABLE";}else throw unavailable;}
            }
        }else if(PlatformAuthority.candidate(definition,subject.entered(),subject.terminal(),subject.suspended(),subject.member(),subject.administrator())){
            if(directory(definition) && !directoryReady(subject))reason="PROFILE_INITIALIZATION_REQUIRED";
            else {decision="CANDIDATE";reason="AUTHORITY_PRESENT";sources.add(definition.source().name());scopeType=definition.scopeType().name();scopeId=definition.scopeType()==CapabilityCatalog.Scope.SELF?subject.id():null;}
        }else if(definition.path()==CapabilityCatalog.Path.PEOPLE_DIRECTORY)reason="MISSING_PLATFORM_MEMBERSHIP";
        if(decision.equals("CANDIDATE") && proof!=null && proof.readable()!=null){dependencies.add(new AuthorizationDependency("SUPPORT_RESOURCE",proof.readable().revision()));dependencies.add(new AuthorizationDependency("SUPPORT_SCOPE",proof.readable().scope().revision()));}
        if(target!=null)audit(context.actor(),subject.id(),requestId,"SUCCEEDED","CURRENT_AUTHORITY_INSPECTED");
        if(decision.equals("CANDIDATE") && proof!=null)visitors.recheckAuthorityProof(subject.id(),VisitorCapability.ScopeType.valueOf(request.resourceType()),request.resourceId(),definition.key(),proof);
        if(decision.equals("CANDIDATE") && domainProof!=null)domains.owner(definition.key()).recheck(subject,request,domainProof);
        if(!now().isBefore(deadline))throw new SsoStateUnavailableException();
        return new Explanation(CapabilityCatalog.PROTOCOL_VERSION,CapabilityCatalog.REVISION,definition.key(),definition.path().name(),decision,reason,List.copyOf(sources),scopeType,scopeId,List.copyOf(dependencies),deadline,definition.remainingChecks());
    }
    private static boolean directory(CapabilityCatalog.Definition definition) {
        return definition.path()==CapabilityCatalog.Path.PEOPLE_DIRECTORY || definition.key().equals("platform.people.directory.read");
    }
    private boolean directoryReady(Facts subject) {
        var current=facts.ownWithReadiness(subject.issuer(),subject.subject());
        if(current==null || !current.sameAuthorization(subject) || current.ready()==null)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return current.ready();
    }
    private boolean available(CapabilityCatalog.Definition definition){return definition.implemented() && (!definition.key().equals("minecraft.authentication_route.change") || legacyRoutesAvailable) && (!definition.key().equals("platform.minecraft_connection.manage") || platformConnectionsAvailable) && (!definition.key().equals("platform.minecraft_source.investigate") || networkSourceAvailable) && (DomainAuthorityRegistry.owned(definition.path())?domains.available(definition.key()):definition.path()!=CapabilityCatalog.Path.VISITOR || resources.available(VisitorCapability.from(definition.key())));}
    private static void validate(AuthorizationRequest request){if(request==null || request.resourceType()==null)invalid();var definition=CapabilityCatalog.require(request.capability());
        if(definition.path()==CapabilityCatalog.Path.VISITOR){if(request.resourceId()==null || !Set.of("SERVER","PROJECT","WORK","ANNOUNCEMENT","POLL").contains(request.resourceType()))invalid();}
        else if(!definition.scopeType().name().equals(request.resourceType()) || (definition.scopeType()==CapabilityCatalog.Scope.PLATFORM && request.resourceId()!=null)
            || ((definition.scopeType()==CapabilityCatalog.Scope.SERVER||definition.scopeType()==CapabilityCatalog.Scope.PROJECT||definition.scopeType()==CapabilityCatalog.Scope.WORK) && request.resourceId()==null))invalid();}
    private void audit(EntryActor actor,UUID target,String requestId,String outcome,String reason){Instant time=now();if(entry.audit(new EntryMapper.Audit(BusinessIds.at(time),actor.issuer(),actor.subject(),"AUTHORIZATION_EXPLAIN_OTHER",target,outcome,reason,null,null,requestId,time,time.plusSeconds(90*86400L)))!=1)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private void failure(EntryActor actor,UUID target,String requestId,String outcome,String reason){try{auditTx.execute(status->{audit(actor,target,requestId,outcome,reason);return null;});}catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
    private Instant now(){return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    private static Instant min(Instant a,Instant b){return a==null?b:b==null?a:a.isBefore(b)?a:b;}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private static <T>T safe(java.util.function.Supplier<T> work){try{return work.get();}catch(ApiException | SsoStateUnavailableException | SecurityStateException expected){throw expected;}
        catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
}
