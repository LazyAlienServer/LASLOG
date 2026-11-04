package org.las.log.server;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Exact scoped review. An approval record is not a game-admission response. */
public final class WhitelistReviewService {
    public record QueueItem(UUID applicationId,UUID principalId,String revision,String rulesVersion,Instant submittedAt,boolean selfReview) { }
    public record RenewalOriginal(UUID entitlementId,String revision,String state,Instant expiresAt) { }
    public record Preview(WhitelistApplicationService.Detail application,UUID applicantPrincipalId,String acceptedRules,RenewalOriginal renewalOriginal) { }
    public record Result(WhitelistApplicationService.Detail application,boolean alreadyProcessed) { }
    public record Entitlement(UUID entitlementId,UUID serverId,UUID applicationId,String source,String state,String revision,Instant createdAt,Instant expiresAt,Instant endedAt) { }
    private record Context(EntryActor actor,Facts caller) { }
    private final WhitelistReviewMapper mapper;private final WhitelistApplicationMapper applications;private final ServerMapper servers;
    private final WhitelistEntitlementLifecycle lifecycle;private final ServerAuthority authority;private final EntryMapper entry;private final AuthorizationFactsMapper facts;
    private final SsoAccessObservationService access;private final SessionTokenCustody sessions;private final String issuer;private final Clock clock;private final TransactionTemplate auditTx;
    private final BanPolicy bans;private final ServerParticipationPolicy participation;
    private final org.las.log.platform.retention.BusinessTextProjection text;
    public WhitelistReviewService(WhitelistReviewMapper mapper,WhitelistApplicationMapper applications,ServerMapper servers,WhitelistEntitlementLifecycle lifecycle,ServerAuthority authority,
            EntryMapper entry,AuthorizationFactsMapper facts,SsoAccessObservationService access,SessionTokenCustody sessions,String issuer,Clock clock,PlatformTransactionManager transactions,BanPolicy bans,ServerParticipationPolicy participation){
        this.mapper=mapper;this.applications=applications;this.servers=servers;this.lifecycle=lifecycle;this.authority=authority;this.entry=entry;this.facts=facts;this.access=access;this.sessions=sessions;this.issuer=issuer;this.clock=clock;
        this.bans=Objects.requireNonNull(bans);this.participation=Objects.requireNonNull(participation);
        this.text=new org.las.log.platform.retention.BusinessTextProjection(applications,clock);
        auditTx=new TransactionTemplate(transactions);auditTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public List<QueueItem> queue(EntryActor actor,UUID server){return safe(()->browser(actor,List.of(),false,context->{var proof=management(context,server);var result=mapper.pending(server).stream().map(row->new QueueItem(row.id(),row.principalId(),Long.toString(row.revision()),Long.toString(row.rulesVersion()),row.submittedAt(),row.principalId().equals(context.caller().id()))).toList();recheck(context,server,proof);return result;}));}
    public Preview preview(EntryActor actor,UUID server,UUID application){return safe(()->browser(actor,List.of(),false,context->{var proof=management(context,server);var row=application(server,application,false);var rule=servers.rules(row.rulesId());if(rule==null || !rule.serverId().equals(server) || rule.version()!=row.rulesVersion())unavailable();RenewalOriginal original=null;if(row.renewalEntitlementId()!=null){var source=mapper.entitlement(row.renewalEntitlementId());if(source==null)unavailable();original=new RenewalOriginal(source.id(),Long.toString(source.revision()),source.state(),source.expiresAt());}var result=new Preview(detail(row),row.principalId(),rule.body(),original);recheck(context,server,proof);return result;}));}
    public Result decide(EntryActor actor,UUID server,UUID application,String decision,String note,Instant expires,boolean confirmed,String expected,String requestId){return decide(actor,server,application,decision,note,expires,confirmed,expected,null,requestId);}
    public Result decide(EntryActor actor,UUID server,UUID application,String decision,String note,Instant expires,boolean confirmed,String expected,String expectedEntitlementRevision,String requestId){return mutation(actor,application,requestId,()->{
        if(!confirmed || decision==null || !Set.of("APPROVE","REJECT").contains(decision) || (decision.equals("REJECT") && expires!=null))invalid();if(expected==null)throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);String normalized=note(note);Instant deadline=precision(expires);
        var initial=browser(actor,List.of(),false,context->{management(context,server);return application(server,application,false);});
        Long sourceRevision=initial.renewalEntitlementId()==null?null:WhitelistApplicationService.revision(expectedEntitlementRevision);if(initial.renewalEntitlementId()==null && expectedEntitlementRevision!=null)invalid();
        Facts target=null;SsoAccessObservation observed=null;if(initial.state().equals("SUBMITTED") && decision.equals("APPROVE")){target=facts.target(initial.principalId());if(target==null || !target.entered() || !issuer.equals(target.issuer()))throw new ApiException(ApiErrorCode.STATE_CONFLICT);observed=access.current(target.subject());}
        Facts selectedTarget=target;SsoAccessObservation selectedObservation=observed;
        return browser(actor,observed==null?List.of():List.of(observed),true,context->{management(context,server);var row=application(server,application,true);
            if(!row.state().equals("SUBMITTED")){management(context,server);return new Result(detail(row),true);}
            new ResourceVersion(row.revision()).requireIfMatch(expected);if(row.revision()==Long.MAX_VALUE)unavailable();boolean self=row.principalId().equals(context.caller().id());if((decision.equals("REJECT") || self) && normalized==null)invalid();
            WhitelistReviewMapper.Entitlement renewalSource=null;if(row.renewalEntitlementId()!=null){renewalSource=mapper.lockEntitlement(row.renewalEntitlementId());if(renewalSource==null || sourceRevision==null || renewalSource.revision()!=sourceRevision)throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);if(!renewalSource.principalId().equals(row.principalId()) || !renewalSource.serverId().equals(server))unavailable();}
            UUID entitlementId=null;Instant originalDeadline=null;ServerParticipationPolicy.Proof eligibility=null;Facts eligibleTarget=null;
            if(decision.equals("APPROVE")){
                bans.requireNotBanned(row.principalId(),server);
                if(selectedTarget==null || selectedObservation==null || selectedObservation.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                facts.shareProfiles(List.of(row.principalId()));var current=facts.target(row.principalId());if(current==null || !current.issuer().equals(selectedTarget.issuer()) || !current.subject().equals(selectedTarget.subject()) || current.suspended() || current.terminal())throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                eligibility=participation.requireEligibility(current,server,row.source().equals("VISITOR_SELF")?"VISITOR":"MEMBER");eligibleTarget=current;
                var original=renewalSource;
                boolean extend=original!=null && original.state().equals("ACTIVE") && original.expiresAt()!=null && now().isBefore(original.expiresAt());
                if(extend){originalDeadline=original.expiresAt();lifecycle.renew(original,row.id(),deadline,context.caller().id(),normalized,actor,requestId);entitlementId=original.id();require(applications.insertRenewalOutcome(new WhitelistApplicationMapper.RenewalOutcome(row.id(),row.principalId(),server,original.id(),entitlementId,"EXTENDED",original.revision()+1,deadline)));}
                else {if(original!=null && (!Set.of("ACTIVE","EXPIRED").contains(original.state()) || original.expiresAt()==null || now().isBefore(original.expiresAt())))throw new ApiException(ApiErrorCode.STATE_CONFLICT);lifecycle.expireScope(row.principalId(),server);Instant time=now();if(deadline!=null && !time.isBefore(deadline))invalid();entitlementId=BusinessIds.at(time);var entitlement=new WhitelistReviewMapper.Entitlement(entitlementId,row.principalId(),server,row.id(),"APPLICATION_APPROVAL",row.source().equals("VISITOR_SELF")?"VISITOR":"MEMBER",time,deadline,"ACTIVE",0,null);require(mapper.insertEntitlement(entitlement));lifecycle.record(entitlement,"CREATED",actor,requestId);if(original!=null)require(applications.insertRenewalOutcome(new WhitelistApplicationMapper.RenewalOutcome(row.id(),row.principalId(),server,original.id(),entitlementId,"REPLACED",0,deadline)));}
            }
            Instant reviewedAt=now();require(mapper.decide(application,decision.equals("APPROVE")?"APPROVED":"REJECTED",decision.equals("APPROVE")?"APPLICATION_APPROVED":"APPLICATION_REJECTED",reviewedAt));
            require(mapper.insertReview(new WhitelistReviewMapper.Review(row.id(),row.principalId(),server,decision,context.caller().id(),reviewedAt,normalized,self,entitlementId)));
            record(context,row,decision,self,requestId);var result=new Result(detail(applications.get(application)),false);management(context,server);
            if(eligibility!=null)participation.recheckEligibility(eligibleTarget,eligibility);if(decision.equals("APPROVE") && ((deadline!=null && !now().isBefore(deadline)) || (originalDeadline!=null && !now().isBefore(originalDeadline))))throw new ApiException(ApiErrorCode.STATE_CONFLICT);return result;
        });});}
    public List<Entitlement> ownEntitlements(EntryActor actor,UUID server){return safe(()->browser(actor,List.of(),false,context->{if(servers.share(server)==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);var result=mapper.own(context.caller().id(),server).stream().map(this::entitlement).toList();if(result.stream().anyMatch(row->row.state().equals("ACTIVE") && row.expiresAt()!=null && !now().isBefore(row.expiresAt())))throw new ApiException(ApiErrorCode.STATE_CONFLICT);return result;}));}
    private DomainAuthority.Proof management(Context context,UUID server){var proof=authority.resolve(context.caller(),new AuthorizationExplanationService.Request("server.whitelist_application.review","SERVER",server));if(!proof.candidate() || (proof.until()!=null && !now().isBefore(proof.until())))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);return proof;}
    private void recheck(Context context,UUID server,DomainAuthority.Proof proof){authority.recheck(context.caller(),new AuthorizationExplanationService.Request("server.whitelist_application.review","SERVER",server),proof);}
    private WhitelistApplicationMapper.Row application(UUID server,UUID id,boolean lock){var row=lock?applications.lock(id):applications.get(id);if(row==null || !row.serverId().equals(server))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);return row;}
    private WhitelistApplicationService.Detail detail(WhitelistApplicationMapper.Row row){if(row==null)unavailable();var review=mapper.review(row.id());var outcome=applications.renewalOutcome(row.id());return WhitelistApplicationService.detail(row,review,outcome,text.fields("APPLICATION",row.id()));}
    private Entitlement entitlement(WhitelistReviewMapper.Entitlement row){boolean due=row.state().equals("ACTIVE") && row.expiresAt()!=null && !now().isBefore(row.expiresAt());return new Entitlement(row.id(),row.serverId(),row.applicationId(),row.source(),due?"EXPIRED":row.state(),Long.toString(row.revision()),row.createdAt(),row.expiresAt(),due?row.expiresAt():row.endedAt());}
    private <T>T browser(EntryActor actor,List<SsoAccessObservation> extra,boolean write,Function<Context,T> work){var observed=access.current(actor.subject());if(!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);var evidence=new ArrayList<>(extra);evidence.add(observed);
        return access.withCurrentAll(evidence,()->sessions.withCurrentLogin(actor.login(),login->{if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!(write?entry.exclusiveGate():entry.shareGate()))unavailable();var caller=facts.own(actor.issuer(),actor.subject());caller(caller);facts.shareProfiles(List.of(caller.id()));caller=facts.own(actor.issuer(),actor.subject());caller(caller);var context=new Context(actor,caller);return text.current(()->work.apply(context));}));}
    private void record(Context context,WhitelistApplicationMapper.Row row,String decision,boolean self,String requestId){require(mapper.advanceGate());Instant time=now();UUID event=BusinessIds.at(time);require(entry.audit(new EntryMapper.Audit(event,context.actor().issuer(),context.actor().subject(),"WHITELIST_APPLICATION_REVIEWED",row.id(),"SUCCEEDED",self?"SELF_REVIEW_"+decision:"REVIEW_"+decision,null,null,requestId,time,time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
        var recipients=new TreeSet<UUID>();recipients.add(row.principalId());recipients.add(context.caller().id());for(var role:servers.assignments(row.serverId()))if(role.state().equals("ACTIVE") && (role.expiresAt()==null || now().isBefore(role.expiresAt())))recipients.add(role.principalId());for(UUID recipient:recipients)require(entry.notify(event,recipient,"WHITELIST_APPLICATION_REVIEWED",time));}
    private <T>T mutation(EntryActor actor,UUID application,String requestId,java.util.function.Supplier<T> work){try{return work.get();}catch(ApiException denied){failure(actor,application,requestId,"DENIED",denied.code().name());throw denied;}catch(SsoStateUnavailableException unavailable){failure(actor,application,requestId,"UNAVAILABLE","SSO_STATE_UNAVAILABLE");throw unavailable;}catch(SecurityStateException expired){failure(actor,application,requestId,"DENIED","SESSION_EXPIRED");throw expired;}catch(RuntimeException unavailable){failure(actor,application,requestId,"UNAVAILABLE","AUTHORIZATION_STATE_UNAVAILABLE");throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
    private void failure(EntryActor actor,UUID application,String requestId,String outcome,String reason){try{auditTx.execute(status->{Instant time=now();require(entry.audit(new EntryMapper.Audit(BusinessIds.at(time),actor.issuer(),actor.subject(),"WHITELIST_REVIEW_ATTEMPT",application,outcome,reason,null,null,requestId,time,time.plusSeconds(90*86400L))));return null;});}catch(RuntimeException unavailable){unavailable();}}
    private static String note(String value){if(value==null)return null;if(value.length()>512)invalid();return ServerText.text(value,512,false,false);}
    private static void caller(Facts caller){if(caller==null || !caller.entered())throw new ApiException(ApiErrorCode.ACCESS_DENIED);if(caller.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);if(caller.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);}
    private Instant now(){return precision(clock.instant());}private static Instant precision(Instant time){return time==null?null:time.truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    private static <T>T safe(java.util.function.Supplier<T> work){try{return work.get();}catch(ApiException | SsoStateUnavailableException | SecurityStateException expected){throw expected;}catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
    private static void require(int count){if(count!=1)unavailable();}private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
