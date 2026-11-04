package org.las.log.server;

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
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Member/independently qualified visitor applications. Submission is never a gameplay decision. */
public final class WhitelistApplicationService {
    public record Item(UUID applicationId,String state,String revision,String rulesVersion,Instant submittedAt,Instant endedAt,String endReason) { }
    public record RenewalCandidate(UUID entitlementId,String revision,Instant expiresAt,Instant windowOpensAt) { }
    public record Overview(UUID serverId,String serverRevision,String intake,String rulesVersion,UUID pendingApplicationId,List<UUID> activeEntitlementIds,Instant cooldownUntil,List<Item> items,List<RenewalCandidate> renewalCandidates) { }
    public record Renewal(UUID entitlementId,Instant submittedExpiresAt) { }
    public record RenewalOutcome(String mode,UUID entitlementId,String revision,Instant expiresAt) { }
    public record Review(String decision,UUID reviewerPrincipalId,Instant reviewedAt,String note,boolean selfReview,UUID entitlementId,String actorKind,UUID banId) {
        @Override public String toString(){return "ApplicationReview[REDACTED]";}
    }
    public record Detail(UUID applicationId,UUID serverId,String state,String revision,UUID rulesId,String rulesVersion,String statement,String source,Instant submittedAt,Instant endedAt,String endReason,Review review,Renewal renewal,RenewalOutcome renewalOutcome,List<String> expiredTextFields) {
        @Override public String toString(){return "WhitelistApplicationDetail[REDACTED]";}
    }
    public record Submitted(UUID applicationId,boolean repeated) { }
    private final WhitelistApplicationMapper mapper;private final ServerMapper servers;private final RuleAcceptanceMapper acceptances;
    private final WhitelistApplicationLifecycle lifecycle;private final EntryMapper entry;private final AuthorizationFactsMapper facts;
    private final SsoAccessObservationService access;private final SessionTokenCustody sessions;private final String issuer;private final Clock clock;private final TransactionTemplate auditTx;
    private final WhitelistReviewMapper reviews;
    private final BanPolicy bans;private final ServerParticipationPolicy participation;private final WhitelistSupportService supports;
    private final org.las.log.platform.retention.BusinessTextProjection text;
    public WhitelistApplicationService(WhitelistApplicationMapper mapper,ServerMapper servers,RuleAcceptanceMapper acceptances,WhitelistApplicationLifecycle lifecycle,
            EntryMapper entry,AuthorizationFactsMapper facts,SsoAccessObservationService access,SessionTokenCustody sessions,String issuer,Clock clock,PlatformTransactionManager transactions,WhitelistReviewMapper reviews,BanPolicy bans,ServerParticipationPolicy participation,WhitelistSupportService supports){
        this.mapper=mapper;this.servers=servers;this.acceptances=acceptances;this.lifecycle=lifecycle;this.entry=entry;this.facts=facts;this.access=access;this.sessions=sessions;this.issuer=issuer;this.clock=clock;
        auditTx=new TransactionTemplate(transactions);auditTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.reviews=Objects.requireNonNull(reviews);
        this.text=new org.las.log.platform.retention.BusinessTextProjection(mapper,clock);
        this.bans=Objects.requireNonNull(bans);this.participation=Objects.requireNonNull(participation);this.supports=Objects.requireNonNull(supports);
    }
    public Overview own(EntryActor actor,UUID serverId){return safe(()->browser(actor,false,subject->{var server=server(serverId);var rows=mapper.own(subject.id(),serverId);if(!subject.member() && rows.isEmpty() && participation.resolve(subject,serverId)==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);var pending=mapper.pending(subject.id(),serverId);var cooldown=cooldown(subject.id(),serverId);
        var support=supports.snapshot(subject.id(),serverId);var candidates=supports.sources(subject.id(),serverId).stream().filter(e->e.expiresAt()!=null).map(e->new RenewalCandidate(e.entitlementId(),Long.toString(e.revision()),e.expiresAt(),e.expiresAt().minusSeconds(30*86400L))).toList();var result=new Overview(serverId,Long.toString(server.revision()),server.intake(),Long.toString(server.rulesVersion()),pending==null?null:pending.id(),support.sourceIds(),cooldown,rows.stream().map(WhitelistApplicationService::item).toList(),candidates);supports.recheck(support);return result;}));}
    public Detail detail(EntryActor actor,UUID serverId,UUID application){return safe(()->browser(actor,false,subject->{server(serverId);return detail(owned(subject,serverId,application,false));}));}
    public Submitted submit(EntryActor actor,UUID serverId,String statement,UUID rulesId,String rulesVersion,boolean confirmed,String expected,String key,String requestId){return mutation(actor,serverId,requestId,()->{
        if(!confirmed || rulesId==null || key==null || !key.matches("[A-Za-z0-9._:-]{8,128}"))invalid();String text=ServerText.text(statement,2000,true,true);long version=version(rulesVersion);
        return browser(actor,true,subject->{var eligibility=participation.require(subject,serverId);var server=server(serverId);if(!server.state().equals("ACTIVE"))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            bans.requireNotBanned(subject.id(),serverId);
            if(!mapper.lockKey(subject.id()+":"+serverId+":"+key))unavailable();String fingerprint=fingerprint(text,rulesId,version);var receipt=mapper.receipt(subject.id(),serverId,key);
            if(receipt!=null){if(!now().isBefore(receipt.expiresAt()) || !Objects.equals(receipt.fingerprint(),fingerprint))throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);var prior=owned(subject,serverId,receipt.applicationId(),false);participation.recheckEligibility(subject,participation.requireEligibility(subject,serverId,prior.source().equals("VISITOR_SELF")?"VISITOR":"MEMBER"));return new Submitted(receipt.applicationId(),true);}
            new ResourceVersion(server.revision()).requireIfMatch(expected);if(!server.intake().equals("OPEN"))throw new ApiException(ApiErrorCode.APPLICATION_INTAKE_PAUSED);
            if(!rulesId.equals(server.rulesId()) || version!=server.rulesVersion())throw new ApiException(ApiErrorCode.STATE_CONFLICT);var acceptance=acceptances.find(subject.id(),serverId,rulesId);
            if(acceptance==null || acceptance.rulesVersion()!=version)throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
            if(mapper.pending(subject.id(),serverId)!=null)throw new ApiException(ApiErrorCode.APPLICATION_ALREADY_PENDING);if(cooldown(subject.id(),serverId)!=null)throw new ApiException(ApiErrorCode.APPLICATION_COOLDOWN);
            if(!supports.snapshot(subject.id(),serverId).sourceIds().isEmpty())throw new ApiException(ApiErrorCode.WHITELIST_ENTITLEMENT_EXISTS);
            Instant time=now();UUID id=BusinessIds.at(time);var row=new WhitelistApplicationMapper.Row(id,subject.id(),serverId,acceptance.id(),rulesId,version,text,eligibility.visitor()==null?"MEMBER_SELF":"VISITOR_SELF",time,"SUBMITTED",0,null,null);
            require(mapper.insert(row));require(mapper.receiptInsert(subject.id(),serverId,key,fingerprint,id,time,time.plusSeconds(86400)));lifecycle.record(row,actor,"WHITELIST_APPLICATION_SUBMITTED",requestId);
            participation.recheckEligibility(subject,eligibility);if(!servers.share(serverId).equals(server))throw new ApiException(ApiErrorCode.STATE_CONFLICT);return new Submitted(id,false);
        });});}
    public Detail withdraw(EntryActor actor,UUID serverId,UUID application,boolean confirmed,String expected,String requestId){return mutation(actor,application,requestId,()->{
        if(!confirmed)invalid();return browser(actor,true,subject->{server(serverId);var row=owned(subject,serverId,application,true);TextRepresentation.require(expected,row.revision(),text.fields("APPLICATION",application),TextRepresentation.APPLICATION);
            if(row.state().equals("SUBMITTED") && row.source().equals("VISITOR_SELF")){participation.reconcileVisitor(subject.id(),serverId);row=mapper.get(application);if(row.state().equals("CLOSED"))return detail(row);}
            if(row.state().equals("WITHDRAWN"))return detail(row);if(!row.state().equals("SUBMITTED"))throw new ApiException(ApiErrorCode.STATE_CONFLICT);if(row.revision()==Long.MAX_VALUE)unavailable();
            var eligibility=row.source().equals("VISITOR_SELF")?participation.requireEligibility(subject,serverId,"VISITOR"):null;
            require(mapper.end(application,"WITHDRAWN","VOLUNTARY_WITHDRAWAL",now()));lifecycle.record(row,actor,"WHITELIST_APPLICATION_WITHDRAWN",requestId);if(eligibility!=null)participation.recheckEligibility(subject,eligibility);return detail(mapper.get(application));
        });});}
    public Submitted renew(EntryActor actor,UUID serverId,UUID entitlementId,String statement,UUID rulesId,String rulesVersion,String entitlementRevision,boolean confirmed,String expected,String key,String requestId){return mutation(actor,entitlementId,requestId,()->{
        if(!confirmed || rulesId==null || entitlementId==null || key==null || !key.matches("[A-Za-z0-9._:-]{8,128}"))invalid();String text=ServerText.text(statement,2000,true,true);long ruleVersion=version(rulesVersion);long checkedRevision=revision(entitlementRevision);
        return browser(actor,true,subject->{var server=server(serverId);if(!server.state().equals("ACTIVE"))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);var original=reviews.lockEntitlement(entitlementId);if(original==null || !original.principalId().equals(subject.id()) || !original.serverId().equals(serverId))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);var eligibility=participation.requireEligibility(subject,serverId,original.eligibility());
            bans.requireNotBanned(subject.id(),serverId);
            if(!mapper.lockKey(subject.id()+":"+serverId+":"+key))unavailable();String fingerprint=renewalFingerprint(entitlementId,checkedRevision,text,rulesId,ruleVersion);var receipt=mapper.receipt(subject.id(),serverId,key);if(receipt!=null){if(!now().isBefore(receipt.expiresAt()) || !Objects.equals(receipt.fingerprint(),fingerprint))throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);var prior=owned(subject,serverId,receipt.applicationId(),false);if(!entitlementId.equals(prior.renewalEntitlementId()))unavailable();participation.recheckEligibility(subject,eligibility);return new Submitted(prior.id(),true);}
            new ResourceVersion(server.revision()).requireIfMatch(expected);if(original.revision()!=checkedRevision)throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);if(!server.intake().equals("OPEN"))throw new ApiException(ApiErrorCode.APPLICATION_INTAKE_PAUSED);if(!rulesId.equals(server.rulesId()) || ruleVersion!=server.rulesVersion())throw new ApiException(ApiErrorCode.STATE_CONFLICT);var acceptance=acceptances.find(subject.id(),serverId,rulesId);if(acceptance==null || acceptance.rulesVersion()!=ruleVersion)throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
            renewalWindow(original);if(mapper.pending(subject.id(),serverId)!=null)throw new ApiException(ApiErrorCode.APPLICATION_ALREADY_PENDING);if(cooldown(subject.id(),serverId)!=null)throw new ApiException(ApiErrorCode.APPLICATION_COOLDOWN);Instant time=now();UUID id=BusinessIds.at(time);var row=new WhitelistApplicationMapper.Row(id,subject.id(),serverId,acceptance.id(),rulesId,ruleVersion,text,original.eligibility().equals("VISITOR")?"VISITOR_SELF":"MEMBER_SELF",time,"SUBMITTED",0,null,null,original.id(),original.expiresAt());require(mapper.insert(row));require(mapper.receiptInsert(subject.id(),serverId,key,fingerprint,id,time,time.plusSeconds(86400)));lifecycle.record(row,actor,"WHITELIST_APPLICATION_SUBMITTED",requestId);renewalWindow(original);participation.recheckEligibility(subject,eligibility);if(!servers.share(serverId).equals(server))throw new ApiException(ApiErrorCode.STATE_CONFLICT);return new Submitted(id,false);
        });});}
    private void renewalWindow(WhitelistReviewMapper.Entitlement row){Instant time=now();if(!row.state().equals("ACTIVE") || row.expiresAt()==null || time.isBefore(row.createdAt()) || time.isBefore(row.expiresAt().minusSeconds(30*86400L)) || !time.isBefore(row.expiresAt()))throw new ApiException(ApiErrorCode.STATE_CONFLICT);}
    private <T>T browser(EntryActor actor,boolean write,Function<Facts,T> work){var observed=access.current(actor.subject());if(!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))throw new SsoStateUnavailableException();
        if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);return access.withCurrent(observed,()->sessions.withCurrentLogin(actor.login(),login->{
            if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!(write?entry.exclusiveGate():entry.shareGate()))unavailable();var subject=facts.own(actor.issuer(),actor.subject());caller(subject);facts.shareProfiles(List.of(subject.id()));subject=facts.own(actor.issuer(),actor.subject());caller(subject);var current=subject;return text.current(()->work.apply(current));
        }));}
    private ServerMapper.Row server(UUID id){var row=servers.share(id);if(row==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);return row;}
    private WhitelistApplicationMapper.Row owned(Facts subject,UUID server,UUID id,boolean lock){var row=lock?mapper.lock(id):mapper.get(id);if(row==null || !row.principalId().equals(subject.id()) || !row.serverId().equals(server))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);return row;}
    private Instant cooldown(UUID principal,UUID server){var deadline=mapper.withdrawalCooldown(principal,server);var rejection=reviews.rejectionCooldown(principal,server);if(rejection!=null && (deadline==null || rejection.isAfter(deadline)))deadline=rejection;var removal=reviews.removalCooldown(principal,server);if(removal!=null && (deadline==null || removal.isAfter(deadline)))deadline=removal;return deadline!=null && now().isBefore(deadline)?deadline:null;}
    private static Item item(WhitelistApplicationMapper.Row row){return new Item(row.id(),row.state(),Long.toString(row.revision()),Long.toString(row.rulesVersion()),row.submittedAt(),row.endedAt(),row.endReason());}
    private Detail detail(WhitelistApplicationMapper.Row row){if(row==null)unavailable();var review=reviews.review(row.id());var outcome=mapper.renewalOutcome(row.id());return detail(row,review,outcome,text.fields("APPLICATION",row.id()));}
    static Detail detail(WhitelistApplicationMapper.Row row,WhitelistReviewMapper.Review review,WhitelistApplicationMapper.RenewalOutcome outcome,List<String> expired){if(row==null)unavailable();var view=review==null?null:new Review(review.decision(),review.reviewer(),review.reviewedAt(),expired.contains("review.note")?null:review.note(),review.selfReview(),review.entitlementId(),review.actorKind(),review.banId());var renewal=row.renewalEntitlementId()==null?null:new Renewal(row.renewalEntitlementId(),row.submittedExpiresAt());var effect=outcome==null?null:new RenewalOutcome(outcome.mode(),outcome.entitlementId(),Long.toString(outcome.revision()),outcome.expiresAt());return new Detail(row.id(),row.serverId(),row.state(),Long.toString(row.revision()),row.rulesId(),Long.toString(row.rulesVersion()),expired.contains("statement")?null:row.statement(),row.source(),row.submittedAt(),row.endedAt(),row.endReason(),view,renewal,effect,expired);}
    private <T>T mutation(EntryActor actor,UUID target,String requestId,java.util.function.Supplier<T> work){try{return work.get();}catch(ApiException denied){failure(actor,target,requestId,"DENIED",denied.code().name());throw denied;}catch(SsoStateUnavailableException unavailable){failure(actor,target,requestId,"UNAVAILABLE","SSO_STATE_UNAVAILABLE");throw unavailable;}catch(SecurityStateException ended){failure(actor,target,requestId,"DENIED","SESSION_EXPIRED");throw ended;}catch(RuntimeException unavailable){failure(actor,target,requestId,"UNAVAILABLE","AUTHORIZATION_STATE_UNAVAILABLE");throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
    private void failure(EntryActor actor,UUID target,String requestId,String outcome,String reason){try{auditTx.execute(status->{Instant time=now();require(entry.audit(new EntryMapper.Audit(BusinessIds.at(time),actor.issuer(),actor.subject(),"WHITELIST_APPLICATION_ATTEMPT",target,outcome,reason,null,null,requestId,time,time.plusSeconds(90*86400L))));return null;});}catch(RuntimeException unavailable){unavailable();}}
    private static String fingerprint(String text,UUID rules,long version){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest((rules+":"+version+":"+text).getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private static String renewalFingerprint(UUID entitlement,long revision,String text,UUID rules,long version){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(("RENEWAL:"+entitlement+":"+revision+":"+rules+":"+version+":"+text).getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private static long version(String value){if(value==null || !value.matches("[1-9][0-9]{0,18}"))invalid();try{return Long.parseLong(value);}catch(NumberFormatException invalid){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    static long revision(String value){if(value==null || !value.matches("0|[1-9][0-9]{0,18}"))invalid();try{return Long.parseLong(value);}catch(NumberFormatException invalid){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    private static void caller(Facts subject){if(subject==null || !subject.entered())throw new ApiException(ApiErrorCode.ACCESS_DENIED);if(subject.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);if(subject.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);}
    private Instant now(){return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    private static <T>T safe(java.util.function.Supplier<T> work){try{return work.get();}catch(ApiException | SsoStateUnavailableException | SecurityStateException expected){throw expected;}catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}}
    private static void require(int count){if(count!=1)unavailable();}private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
