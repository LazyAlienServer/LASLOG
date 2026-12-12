package org.las.log.platform.entry;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.List;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper.Invitation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit invitation entry. Queries happen before locks; exact SSO/domain facts are pinned at commit. */
public final class PlatformEntryService {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(PlatformEntryService.class);
    public record Initialization(String state,List<String> missing) { }
    public record EntryState(String relationship, UUID principalId, boolean administrator, String revision,Initialization initialization) { }
    private static final EntryState UNENTERED=new EntryState("UNENTERED",null,false,null,new Initialization("NOT_APPLICABLE",List.of()));
    public record Inspect(UUID invitationId,String kind,String state,Instant expiresAt,int remaining,boolean alreadyRedeemed,boolean alreadyMember,List<InvitationGrantService.View> grants,List<MemberInvitationOwner.Offer> memberServers) { }
    public record Redeemed(UUID invitationId,String relationship,Instant redeemedAt,boolean repeated,List<UUID> entitlementIds,String deferredState) {
        public Redeemed(UUID invitationId,String relationship,Instant redeemedAt,boolean repeated){this(invitationId,relationship,redeemedAt,repeated,List.of(),null);}
    }
    public record IssueCommand(String kind,UUID targetPrincipalId,int maxRedemptions,int lifetimeDays,List<InvitationGrant> grants,List<MemberInvitationOwner.Grant> serverEntitlements,String reason) {
        public IssueCommand(String kind,UUID targetPrincipalId,int maxRedemptions,int lifetimeDays){this(kind,targetPrincipalId,maxRedemptions,lifetimeDays,List.of());}
        public IssueCommand(String kind,UUID targetPrincipalId,int maxRedemptions,int lifetimeDays,List<InvitationGrant> grants){this(kind,targetPrincipalId,maxRedemptions,lifetimeDays,grants,List.of(),null);}
        @Override public String toString(){return "InvitationIssueCommand[REDACTED]";}
    }
    public record Issued(UUID invitationId,Instant expiresAt,String token,boolean repeated) {
        @Override public String toString(){return "IssuedInvitation[REDACTED]";}
    }
    private final EntryMapper mapper;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final BrowserLoginAuthority browser;
    private final InvitationSecrets secrets;
    private final Clock clock;
    private final TransactionTemplate auditTransaction;
    private final TransactionTemplate activationTransaction;
    private final InvitationGrantService grants;
    private final org.las.log.identity.session.PasswordEvidenceCustody passwords;
    private final MemberInvitationOwner members;
    private volatile boolean activationEnabled=true;
    private Instant nextBacklogReport=Instant.MIN; // Only advanced by the non-overlapping retention tick.
    public PlatformEntryService(EntryMapper mapper,SsoAccessObservationService access,SessionTokenCustody sessions,
            InvitationSecrets secrets,Clock clock,PlatformTransactionManager transactions) {
        this(mapper,access,sessions,secrets,clock,transactions,null,null);
    }
    public PlatformEntryService(EntryMapper mapper,SsoAccessObservationService access,SessionTokenCustody sessions,
            InvitationSecrets secrets,Clock clock,PlatformTransactionManager transactions,InvitationGrantService grants,
             org.las.log.identity.session.PasswordEvidenceCustody passwords) {
        this(mapper,access,sessions,secrets,clock,transactions,grants,passwords,null);
    }
    public PlatformEntryService(EntryMapper mapper,SsoAccessObservationService access,SessionTokenCustody sessions,
            InvitationSecrets secrets,Clock clock,PlatformTransactionManager transactions,InvitationGrantService grants,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,MemberInvitationOwner members) {
        this.mapper=mapper;this.access=access;this.sessions=sessions;this.secrets=secrets;this.clock=clock;
        browser=new BrowserLoginAuthority(mapper,sessions,access);
        auditTransaction=new TransactionTemplate(transactions);
        auditTransaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        activationTransaction=new TransactionTemplate(transactions);
        activationTransaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        activationTransaction.setTimeout(5);
        this.grants=grants;this.passwords=passwords;this.members=members;
    }
    public EntryState entry(EntryActor actor,String requestId) {
        return protectedOperation(actor,"ENTRY_STATE",null,requestId,false,false,true,()-> {
            var principal=mapper.findPrincipal(actor.issuer(),actor.subject());
            if(principal==null) return UNENTERED;
            checkPrincipal(principal);
            var profile=mapper.entryProfile(principal.id());
            if(profile==null) return UNENTERED;
            if(profile.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
            List<String> missing=profile.hasHandle()?(profile.hasRequiredContact()?List.of():List.of("QQ"))
                    : (profile.hasRequiredContact()?List.of("HANDLE"):List.of("HANDLE","QQ"));
            var initialization=new Initialization(missing.isEmpty()?"READY":"PENDING_INITIALIZATION",missing);
            return new EntryState(profile.member()?"MEMBER":"VISITOR",principal.id(),mapper.activeAdministrator(principal.id()),
                    Long.toString(profile.revision()),initialization);
        });
    }
    public Inspect inspect(EntryActor actor,String token,String requestId) {
        UUID id=reference(actor,token,"INVITATION_INSPECT",requestId);
        return protectedOperation(actor,"INVITATION_INSPECT",id,requestId,()-> {
            var invitation=verified(mapper.invitation(id),token);
            var principal=mapper.findPrincipal(actor.issuer(),actor.subject());
            if(principal!=null) {checkPrincipal(principal);checkProfile(mapper.profile(principal.id()));}
            target(invitation,principal==null?null:principal.id());
            var prior=principal==null?null:mapper.redemption(id,principal.id());
            var profile=principal==null?null:mapper.profile(principal.id());
            boolean member=profile!=null && profile.member();
            if(prior==null) usable(invitation);
            boolean memberInvite="MEMBER_INVITATION".equals(invitation.kind());
            return new Inspect(id,invitation.kind(),effectiveState(invitation),invitation.expiresAt(),invitation.maximum()-invitation.redeemed(),prior!=null,
                    member && memberInvite,snapshot(invitation),memberOffers(invitation));
        });
    }
    public Redeemed redeem(EntryActor actor,String token,boolean confirmed,String requestId) {
        return redeem(actor,token,confirmed,List.of(),requestId);
    }
    public Redeemed redeem(EntryActor actor,String token,boolean confirmed,List<MemberInvitationOwner.Consent> consents,String requestId) {
        if(consents==null || consents.size()>10)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if(!confirmed) {recordFailure(actor,"INVITATION_REDEEM",null,requestId,"DENIED","INVALID_REQUEST");throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
        UUID id=reference(actor,token,"INVITATION_REDEEM",requestId);
        return protectedOperation(actor,"INVITATION_REDEEM",id,requestId,true,false,()-> {
            var invitation=verified(mapper.lockInvitation(id),token);
            mapper.ensurePrincipal(new EntryMapper.Principal(org.las.log.api.BusinessIds.at(now()),actor.issuer(),actor.subject(),false));
            var principal=mapper.lockPrincipal(actor.issuer(),actor.subject());checkPrincipal(principal);
            var profile=mapper.profile(principal.id());checkProfile(profile);target(invitation,principal.id());
            var prior=mapper.redemption(id,principal.id());
            if(prior!=null) {
                var bundle=mapper.lockDeferred(id,principal.id());
                boolean attached=hasMemberOffers(invitation);
                String state=bundle==null?(invitation.kind().equals("SCOPED_VISITOR")||attached?"APPLIED":null):bundle.state();
                var ids=attached && "APPLIED".equals(state)?memberOwner().granted(id,principal.id()):List.<UUID>of();
                return new Redeemed(id,prior.relationship(),prior.redeemedAt(),true,ids,state);
            }
            if(profile!=null && profile.member() && invitation.kind().equals("MEMBER_INVITATION")) {
                usable(invitation);return new Redeemed(id,"MEMBER",null,false);
            }
            usable(invitation);Instant now=now();String before=profile==null?"UNENTERED":relationship(profile);
            boolean member="MEMBER_INVITATION".equals(invitation.kind());
            if(profile==null) require(mapper.insertProfile(principal.id(),now,member));
            else if(member)require(mapper.promote(principal.id()));
            String after=member?"MEMBER":profile==null?"VISITOR":relationship(profile);
            require(mapper.insertRedemption(new EntryMapper.Redemption(id,principal.id(),now,after)));
            boolean scoped="SCOPED_VISITOR".equals(invitation.kind()),attached=hasMemberOffers(invitation);
            if(!attached && !consents.isEmpty())throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            boolean pending=(scoped || attached) && !mapper.peopleReady(principal.id());
            List<UUID> entitlementIds=List.of();
            if(pending) {
                if(scoped){requireGrants();grants.preflight(actor,principal.id(),id);}
                if(attached)memberOwner().preflight(actor,principal.id(),invitation,consents);
                insertDeferred(invitation,principal.id(),consents,now);
            } else {
                if(attached)entitlementIds=memberOwner().apply(actor,principal.id(),invitation,consents,requestId);
                if(scoped){requireGrants();grants.apply(actor,principal.id(),id,requestId);}
            }
            require(mapper.incrementInvitation(id));
            UUID event=audit(actor,"INVITATION_REDEEM",id,"SUCCEEDED","REDEEMED",before,after,requestId,now);
            require(mapper.notify(event,principal.id(),"INVITATION_REDEEMED",now));
            if(!principal.id().equals(invitation.issuerId()))require(mapper.notify(event,invitation.issuerId(),"INVITATION_REDEEMED",now));
            if(scoped)grants.recheck(id);
            if(attached){if(pending)memberOwner().preflight(actor,principal.id(),invitation,consents);else memberOwner().recheck(id,principal.id(),consents);}
            commitBefore(invitation.expiresAt());
            return new Redeemed(id,after,now,false,entitlementIds,pending?"PENDING":(scoped||attached)?"APPLIED":null);
        });
    }
    public Issued issue(EntryActor actor,IssueCommand command,String key,String requestId) {
        try{if(command!=null){if(command.reason()!=null && command.reason().length()>512)throw new ApiException(ApiErrorCode.INVALID_REQUEST);command=new IssueCommand(command.kind(),command.targetPrincipalId(),command.maxRedemptions(),command.lifetimeDays(),InvitationGrantService.canonical(command.grants()),MemberInvitationOwner.canonical(command.serverEntitlements()),command.reason()==null?null:org.las.log.server.ServerText.text(command.reason(),512,true,false));}}
        catch(ApiException invalid){recordFailure(actor,"INVITATION_ISSUE",null,requestId,"DENIED","INVALID_REQUEST");throw invalid;}
        try{validate(command,key);}
        catch(ApiException invalid){recordFailure(actor,"INVITATION_ISSUE",null,requestId,"DENIED","INVALID_REQUEST");throw invalid;}
        var normalized=command;
        boolean attached=!normalized.serverEntitlements().isEmpty();return protectedOperation(actor,"INVITATION_ISSUE",null,requestId,"SCOPED_VISITOR".equals(normalized.kind())||attached,"SCOPED_VISITOR".equals(normalized.kind())||attached,()-> {
            var admin=administrator(actor);
            if(normalized.targetPrincipalId()!=null && !mapper.knownProfile(normalized.targetPrincipalId())) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            mapper.lockIssueKey(admin.id()+":"+key);
            String fingerprint=fingerprint(normalized);var receipt=mapper.receipt(admin.id(),key);
            if(receipt!=null) {
                if(!now().isBefore(receipt.expiresAt()) || !java.util.Objects.equals(receipt.fingerprint(),fingerprint)) throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                var previous=mapper.invitation(receipt.invitationId());
                return new Issued(previous.id(),previous.expiresAt(),null,true); // never replay raw bearer
            }
            Instant now=now();UUID id=org.las.log.api.BusinessIds.at(now);var secret=secrets.issue(id);
            var invitation=new Invitation(id,admin.id(),normalized.kind(),normalized.targetPrincipalId(),normalized.maxRedemptions(),0,
                    now,now.plusSeconds(normalized.lifetimeDays()*86400L),"ACTIVE",null,secret.keyId(),secret.digest());
            require(mapper.insertInvitation(invitation));
            if(normalized.kind().equals("SCOPED_VISITOR")){requireGrants();grants.capture(id,normalized.grants());}
            if(attached)memberOwner().capture(id,normalized.serverEntitlements(),normalized.reason());
            require(mapper.insertReceipt(admin.id(),key,fingerprint,id,now,now.plusSeconds(86400)));
            audit(actor,"INVITATION_ISSUE",id,"SUCCEEDED","ISSUED",null,null,requestId,now);
            if(normalized.kind().equals("SCOPED_VISITOR"))grants.recheck(id);
            if(attached)memberOwner().recheckIssue(id,normalized.serverEntitlements());
            return new Issued(id,invitation.expiresAt(),secret.token(),false);
        });
    }
    public Inspect administratorDetail(EntryActor actor,UUID id,String requestId) {
        return protectedOperation(actor,"INVITATION_DETAIL",id,requestId,()-> {
            administrator(actor);var row=mapper.invitation(id);if(row==null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            return new Inspect(id,row.kind(),effectiveState(row),row.expiresAt(),row.maximum()-row.redeemed(),false,false,snapshot(row),memberOffers(row));
        });
    }
    public void revoke(EntryActor actor,UUID id,String requestId) {
        protectedOperation(actor,"INVITATION_REVOKE",id,requestId,true,false,()-> {
            administrator(actor);var row=mapper.lockInvitation(id);if(row==null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            if("REVOKED".equals(row.state()) || mapper.explicitlyRevoked(id))return null;
            Instant time=now();
            if(!("ACTIVE".equals(row.state()) && row.redeemed()<row.maximum() && time.isBefore(row.expiresAt())) && !mapper.deferredDueExists(id))usable(row);
            require(mapper.revoke(id,time));audit(actor,"INVITATION_REVOKE",id,"SUCCEEDED","REVOKED",null,null,requestId,time);return null;
        });
    }
    private <T>T protectedOperation(EntryActor actor,String action,UUID target,String requestId,Supplier<T> work) {
        return protectedOperation(actor,action,target,requestId,false,false,work);
    }
    private <T>T protectedOperation(EntryActor actor,String action,UUID target,String requestId,boolean exclusive,boolean recent,Supplier<T> work) {
        return protectedOperation(actor,action,target,requestId,exclusive,recent,false,work);
    }

    private <T>T protectedOperation(EntryActor actor,String action,UUID target,String requestId,boolean exclusive,boolean recent,boolean ordinary,Supplier<T> work) {
        try {
            Supplier<T> guarded=()->{
                Supplier<T> command=()->{if(!(exclusive?mapper.exclusiveGate():mapper.shareGate()))throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return work.get();};
                if(!recent)return command.get();if(passwords==null)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                try{return passwords.withRecent(actor.login(),command);}catch(org.las.log.identity.session.SecurityStateException required){throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);}
            };
            return ordinary?browser.ordinary(actor,guarded):browser.qualified(actor,guarded);
        } catch(ApiException denied) {
            recordFailure(actor,action,target,requestId,"DENIED",denied.code().name());throw denied;
        } catch(SsoStateUnavailableException unavailable) {
            recordFailure(actor,action,target,requestId,"UNAVAILABLE","SSO_STATE_UNAVAILABLE");throw unavailable;
        } catch(RuntimeException failure) {
            recordFailure(actor,action,target,requestId,"UNAVAILABLE","AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }
    private EntryMapper.Principal administrator(EntryActor actor) {
        var principal=mapper.findPrincipal(actor.issuer(),actor.subject());
        if(principal==null) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        checkPrincipal(principal);
        var facts=mapper.shareProfile(principal.id())?mapper.profileWithReadiness(principal.id()):null;
        org.las.log.authorization.PlatformAuthority.require("platform.invitation.manage",principal,facts==null?null:facts.base(),mapper.activeAdministrator(principal.id()));
        org.las.log.authorization.PeopleAdmission.requireCaller(facts!=null && facts.ready());
        return principal;
    }
    private Invitation verified(Invitation invitation,String token) {
        if(invitation==null || !secrets.matches(token,invitation.keyId(),invitation.digest())) throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        return invitation;
    }
    private List<InvitationGrantService.View> snapshot(Invitation invitation){if(!invitation.kind().equals("SCOPED_VISITOR"))return List.of();requireGrants();var rows=grants.views(invitation.id());if(rows.isEmpty())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return rows;}
    private void requireGrants(){if(grants==null)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private boolean hasMemberOffers(Invitation invitation){return mapper.memberGrantCount(invitation.id())>0;}
    private MemberInvitationOwner memberOwner(){if(members==null)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return members;}
    private List<MemberInvitationOwner.Offer> memberOffers(Invitation invitation){return hasMemberOffers(invitation)?memberOwner().offers(invitation.id()):List.of();}
    public record Bundle(UUID invitationId,String relationship,Instant redeemedAt,String state,String reason,String revision,
            Instant activateBefore,Instant completedAt,List<UUID> entitlementIds,List<MemberInvitationOwner.Offer> consentChanges) { }
    private record SavedConsent(UUID principal,Bundle receipt) { }

    public Bundle ownBundle(EntryActor actor,UUID id,String requestId) {
        return protectedOperation(actor,"INVITATION_REDEMPTION_READ",id,requestId,false,false,true,()-> {
            UUID principal=ownPrincipal(actor);
            var receipt=mapper.redemption(id,principal);
            if(receipt==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            var bundle=mapper.deferred(id,principal);
            var invitation=mapper.invitation(id);
            boolean attached=hasMemberOffers(invitation);
            var values=attached && (bundle==null || "APPLIED".equals(bundle.state()))?memberOwner().granted(id,principal):List.<UUID>of();
            var changes=bundle!=null && "CONSENT_STALE".equals(bundle.reason()) && !expired(bundle)
                    ? changedOffers(id,principal):List.<MemberInvitationOwner.Offer>of();
            String state=bundle==null?(invitation.kind().equals("SCOPED_VISITOR")||attached?"APPLIED":"NONE"):bundle.state();
            return new Bundle(id,receipt.relationship(),receipt.redeemedAt(),state,bundle==null?null:bundle.reason(),
                    bundle==null?null:Long.toString(bundle.revision()),bundle==null?null:bundle.activateBefore(),bundle==null?null:bundle.completedAt(),values,changes);
        });
    }

    public Bundle updateConsents(EntryActor actor,UUID id,long revision,List<MemberInvitationOwner.Consent> changes,String requestId) {
        if(changes.isEmpty() || changes.size()>10 || revision<0 || new java.util.HashSet<>(changes).size()!=changes.size())throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        SavedConsent accepted=protectedOperation(actor,"INVITATION_SERVER_CONSENT",id,requestId,true,false,()-> {
            UUID owner=ownPrincipal(actor);
            var invitation=mapper.lockInvitation(id);
            var bundle=mapper.lockDeferred(id,owner);
            if(invitation==null || bundle==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            if(bundle.revision()!=revision)throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
            if(!"CONSENT_STALE".equals(bundle.reason()) || expired(bundle))throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            verifySeal(invitation,bundle);
            var required=changedConsents(id,deferredConsents(id,owner));
            if(required.size()!=changes.size() || !new java.util.HashSet<>(required).equals(new java.util.HashSet<>(changes)))
                throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
            Instant time=now();
            for(var change:required)require(mapper.updateDeferredConsent(consentRow(id,owner,change,time)));
            require(mapper.updateDeferred(id,owner,revision,"PENDING","RETRY",time,0,time,null));
            audit(actor,"INVITATION_SERVER_CONSENT",id,"SUCCEEDED","CONSENT_UPDATED",null,null,requestId,time);
            if(expired(bundle))throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
            var original=mapper.redemption(id,owner);
            return new SavedConsent(owner,new Bundle(id,original.relationship(),original.redeemedAt(),"PENDING","RETRY",
                    Long.toString(revision+1),bundle.activateBefore(),null,List.of(),List.of()));
        });
        activateDeferred(actor,accepted.principal(),id,requestId);
        return accepted.receipt();
    }

    private UUID ownPrincipal(EntryActor actor) {
        var identity=mapper.findPrincipal(actor.issuer(),actor.subject());
        if(identity==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        checkPrincipal(identity);checkProfile(mapper.profile(identity.id()));return identity.id();
    }

    private List<MemberInvitationOwner.Offer> changedOffers(UUID invitation,UUID principal) {
        var old=deferredConsents(invitation,principal);
        return memberOwner().offers(invitation).stream().filter(MemberInvitationOwner.Offer::usable)
                .filter(offer->old.stream().noneMatch(consentOf(offer)::equals)).toList();
    }

    private static MemberInvitationOwner.Consent consentOf(MemberInvitationOwner.Offer offer) {
        return new MemberInvitationOwner.Consent(offer.serverId(),offer.rulesId(),offer.rulesVersion(),offer.serverRevision());
    }

    private List<MemberInvitationOwner.Consent> deferredConsents(UUID invitation,UUID principal) {
        return mapper.deferredConsents(invitation,principal).stream().map(c->new MemberInvitationOwner.Consent(c.serverId(),c.rulesId(),
                Long.toString(c.rulesVersion()),Long.toString(c.serverRevision()))).toList();
    }
    private List<MemberInvitationOwner.Consent> changedConsents(UUID invitation,List<MemberInvitationOwner.Consent> previous) {
        var current=memberOwner().currentConsents(invitation);
        if(previous.size()!=current.size() || previous.stream().anyMatch(old->current.stream().noneMatch(c->c.serverId().equals(old.serverId()))))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return current.stream().filter(c->!previous.contains(c)).toList();
    }

    public void activateDeferred(EntryActor actor,UUID requestedPrincipal,String requestId) {
        activateDeferred(actor,requestedPrincipal,null,requestId);
    }
    private void activateDeferred(EntryActor actor,UUID requestedPrincipal,UUID requestedInvitation,String requestId) {
        if(!activationEnabled)return;
        try {
            var observed=access.currentLocal(actor.subject());
            var candidates=withWake(actor,observed,false,()-> {
                UUID principal=ownPrincipal(actor);
                if((requestedPrincipal!=null && !principal.equals(requestedPrincipal)) || !mapper.peopleReady(principal))return List.<EntryMapper.Deferred>of();
                if(requestedInvitation==null)return mapper.dueDeferred(principal,now(),4);
                var exact=mapper.deferred(requestedInvitation,principal);
                return exact!=null && "PENDING".equals(exact.state()) && "RETRY".equals(exact.reason()) && !now().isBefore(exact.nextAttemptAt())
                        ?List.of(exact):List.<EntryMapper.Deferred>of();
            });
            for(var candidate:candidates) {
                try {withWake(actor,observed,true,()->{activateOne(actor,candidate,requestId);return null;});}
                catch(RuntimeException failure) {
                    try {scheduleRetry(candidate,failure instanceof EvidenceConflict);}
                    catch(RuntimeException unavailable) {LOG.warn("Invitation activation retry metadata unavailable");}
                }
            }
        } catch(ApiException | SsoStateUnavailableException ineligible) {
            // A later eligible wake may have current evidence; no refresh or detached authorization.
        } catch(RuntimeException unavailable) {LOG.warn("Invitation activation wake unavailable");}
    }

    private <T>T withWake(EntryActor actor,org.las.log.identity.access.SsoAccessObservation observed,boolean exclusive,Supplier<T> work) {
        if(!actor.issuer().equals(observed.issuer()) || observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new SsoStateUnavailableException();
        return access.withCurrentForWake(observed,()->sessions.withCurrentLogin(actor.login(),login->{
                if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject())
                        || mapper.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)
                    throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                if(!(exclusive?mapper.exclusiveGate():mapper.shareGate()))throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return work.get();
        }));
    }

    private void activateOne(EntryActor actor,EntryMapper.Deferred candidate,String requestId) {
        var invitation=mapper.lockInvitation(candidate.invitationId());
        var bundle=mapper.lockDeferred(candidate.invitationId(),candidate.principalId());
        if(invitation==null || bundle==null || !"PENDING".equals(bundle.state()) || bundle.revision()!=candidate.revision())return;
        if(expired(bundle)){finish(bundle,"CLOSED","DEADLINE");return;}
        UUID principal=ownPrincipal(actor);
        if(!bundle.principalId().equals(principal) || !mapper.peopleReady(principal))return;
        verifySeal(invitation,bundle);
        if(mapper.hasInvitationSource(invitation.id(),principal))throw new EvidenceConflict();
        boolean scoped=invitation.kind().equals("SCOPED_VISITOR");
        var consent=scoped?List.<MemberInvitationOwner.Consent>of():deferredConsents(invitation.id(),principal);
        if(!scoped && !changedConsents(invitation.id(),consent).isEmpty()) {
            Instant time=now();
            require(mapper.updateDeferred(invitation.id(),principal,bundle.revision(),"PENDING","CONSENT_STALE",time,0,time,null));
            UUID event=audit(actor,"INVITATION_BUNDLE_CONSENT_STALE",invitation.id(),"SUCCEEDED","CONSENT_STALE",null,null,requestId,time);
            require(mapper.notify(event,principal,"INVITATION_BUNDLE_CONSENT_STALE",time));
            commitBefore(bundle.activateBefore());
            return;
        }
        if(scoped)grants.apply(actor,principal,invitation.id(),requestId);
        else memberOwner().apply(actor,principal,invitation,consent,requestId);
        Instant time=now();
        UUID event=audit(actor,"INVITATION_BUNDLE_APPLIED",invitation.id(),"SUCCEEDED","APPLIED",null,null,requestId,time);
        require(mapper.notify(event,principal,"INVITATION_BUNDLE_APPLIED",time));
        if(!principal.equals(invitation.issuerId()))require(mapper.notify(event,invitation.issuerId(),"INVITATION_BUNDLE_APPLIED",time));
        finish(bundle,"APPLIED","APPLIED");
        if(scoped)grants.recheck(invitation.id());else memberOwner().recheck(invitation.id(),principal,consent);
        commitBefore(bundle.activateBefore());
    }

    private static final class EvidenceConflict extends RuntimeException { }
    private void verifySeal(Invitation invitation,EntryMapper.Deferred bundle) {
        if(invitation.targetId()!=null && !invitation.targetId().equals(bundle.principalId()))throw new EvidenceConflict();
        Seal seal;
        try {seal=packageSeal(invitation);}catch(ApiException missing){throw new EvidenceConflict();}
        if("REVOKED".equals(invitation.state()) || mapper.explicitlyRevoked(invitation.id()) || !bundle.packageDigest().equals(seal.digest())
                || !java.util.Objects.equals(bundle.activateBefore(),seal.deadline()))throw new EvidenceConflict();
    }

    private boolean expired(EntryMapper.Deferred bundle) {return bundle.activateBefore()!=null && !now().isBefore(bundle.activateBefore());}

    private void commitBefore(Instant deadline) {
        if(deadline==null)return;
        var check=(Runnable)()->{if(!now().isBefore(deadline))throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);};
        check.run();
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void beforeCommit(boolean readOnly){check.run();}
                });
    }

    private void finish(EntryMapper.Deferred bundle,String state,String reason) {
        Instant time=now();
        require(mapper.updateDeferred(bundle.invitationId(),bundle.principalId(),bundle.revision(),state,reason,time,0,null,time));
        mapper.deleteDeferredConsents(bundle.invitationId(),bundle.principalId());
    }

    private void scheduleRetry(EntryMapper.Deferred candidate,boolean conflict) {
        activationTransaction.executeWithoutResult(status->{
            mapper.boundDeferredWait();
            if(!mapper.exclusiveGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var bundle=mapper.lockDeferred(candidate.invitationId(),candidate.principalId());
            if(bundle==null || !"PENDING".equals(bundle.state()) || bundle.revision()!=candidate.revision())return;
            if(expired(bundle)){finish(bundle,"CLOSED","DEADLINE");return;}
            int attempt=Math.min(bundle.attemptCount()+1,11);
            Instant time=now();
            if(conflict)LOG.warn("Invitation bundle isolated because sealed authority or prior sources could not be reconciled");
            require(mapper.updateDeferred(bundle.invitationId(),bundle.principalId(),bundle.revision(),"PENDING",conflict?"EVIDENCE_CONFLICT":"RETRY",
                    time,attempt,time.plusSeconds(15L << (attempt-1)),null));
        });
    }

    private void insertDeferred(Invitation invitation,UUID principal,List<MemberInvitationOwner.Consent> consents,Instant time) {
        var seal=packageSeal(invitation);
        require(mapper.insertDeferred(new EntryMapper.Deferred(invitation.id(),principal,"PENDING","NOT_READY",seal.digest(),seal.deadline(),0,time,0,time,null)));
        for(var consent:consents)require(mapper.insertDeferredConsent(consentRow(invitation.id(),principal,consent,time)));
    }

    @org.springframework.context.event.EventListener
    public void profileInitialized(org.las.log.platform.profile.ProfileInitializationCommittedEvent event) {
        if(event.ready())activateDeferred(event.actor(),event.principalId(),"profile-write");
    }
    public void wakeAfterLogin(String issuer,UUID subject,org.las.log.identity.session.LocalLoginHandle login) {
        activateDeferred(new EntryActor(issuer,subject,login),null,"login-wake");
    }
    public void pauseActivationForStartup(){activationEnabled=false;}
    public void resumeActivationAfterStartup(){activationEnabled=true;}
    public void closeExpiredBundles() {
        activationTransaction.executeWithoutResult(status->{
            mapper.boundDeferredWait();
            if(mapper.exclusiveGate() && mapper.closeDeferredBatch(now(),64,false)==64)LOG.warn("Invitation deadline sweep reached its batch limit");
        });
        Instant time=now();
        if(time.isBefore(nextBacklogReport))return;
        nextBacklogReport=time.plusSeconds(60);
        final int sampleLimit=257;
        var backlog=mapper.deferredBacklog(sampleLimit);
        if(backlog.sampled()!=0)LOG.info("Invitation backlog sampled={}, capped={}, retrying={}, oldestAgeSeconds={}",
                backlog.sampled(),backlog.sampled()==sampleLimit,backlog.retrying(),java.time.Duration.between(backlog.oldest(),time).toSeconds());
    }
    public void closeUnverifiedRestoredBundles() {
        for(int passes=0;passes<10000;passes++) {
            int closed=activationTransaction.execute(status->{
                mapper.boundDeferredWait();
                if(!mapper.exclusiveGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return mapper.closeDeferredBatch(now(),64,true);
            });
            if(closed==0)return;
        }
        throw new IllegalStateException("Invitation restore reconciliation exceeded startup budget");
    }
    private static EntryMapper.DeferredConsent consentRow(UUID invitation,UUID principal,MemberInvitationOwner.Consent consent,Instant time) {
        return new EntryMapper.DeferredConsent(invitation,principal,consent.serverId(),consent.rulesId(),Long.parseLong(consent.rulesVersion()),Long.parseLong(consent.serverRevision()),time);
    }
    private record SealedItem(String key,Instant deadline) { }
    private record Seal(String digest,Instant deadline) { }
    private Seal packageSeal(Invitation invitation) {
        var items=invitation.kind().equals("SCOPED_VISITOR")
                ?snapshot(invitation).stream().map(v->new SealedItem(v.capability()+":"+v.scopeType()+":"+v.scopeId(),v.expiresAt())).toList()
                :memberOwner().sealedServers(invitation.id()).stream().map(v->new SealedItem(v.serverId().toString(),v.expiresAt())).toList();
        String text=invitation.id()+"|"+invitation.kind()+"|"+invitation.issuerId()+"|"+invitation.targetId()+"|"+items;
        return new Seal(digest(text),items.stream().map(SealedItem::deadline).filter(java.util.Objects::nonNull).min(Instant::compareTo).orElse(null));
    }
    private static String digest(String value) {try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private void usable(Invitation invitation) {
        if(!"ACTIVE".equals(invitation.state()) || invitation.redeemed()>=invitation.maximum()) throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        usableTime(invitation);
    }
    private void usableTime(Invitation invitation) {if(!now().isBefore(invitation.expiresAt())) throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);}
    private String effectiveState(Invitation invitation) {
        return "ACTIVE".equals(invitation.state()) && !now().isBefore(invitation.expiresAt())?"EXPIRED":invitation.state();
    }
    private static void target(Invitation row,UUID principal) {
        if(row.targetId()!=null && !row.targetId().equals(principal)) throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
    }
    private void checkPrincipal(EntryMapper.Principal principal) {if(principal.terminal() || mapper.profileSuppressed(principal.id())) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);}
    private static void checkProfile(EntryMapper.Profile profile) {if(profile!=null && profile.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);}
    private static String relationship(EntryMapper.Profile profile) {return profile.member()?"MEMBER":"VISITOR";}
    private UUID audit(EntryActor actor,String action,UUID target,String outcome,String reason,String before,String after,String requestId,Instant now) {
        UUID id=org.las.log.api.BusinessIds.at(now);require(mapper.audit(new EntryMapper.Audit(id,actor.issuer(),actor.subject(),action,target,outcome,reason,before,after,
                requestId,now,"SUCCEEDED".equals(outcome)?now.atOffset(java.time.ZoneOffset.UTC).plusYears(2).toInstant():now.plusSeconds(90*86400L))));return id;
    }
    private void recordFailure(EntryActor actor,String action,UUID target,String requestId,String outcome,String reason) {
        try{auditTransaction.execute(status->{audit(actor,action,target,outcome,reason,null,null,requestId,now());return null;});}
        catch(RuntimeException unavailable){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
    private UUID reference(EntryActor actor,String token,String action,String requestId) {
        try{return secrets.reference(token);}
        catch(ApiException invalid){recordFailure(actor,action,null,requestId,"DENIED",invalid.code().name());throw invalid;}
    }
    private Instant now(){return clock.instant().truncatedTo(ChronoUnit.MICROS);}
    private static void require(int count){if(count!=1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private static void validate(IssueCommand command,String key) {
        if(command==null || command.kind()==null || !java.util.Set.of("MEMBER_INVITATION","BASIC_VISITOR","SCOPED_VISITOR").contains(command.kind())
                || command.maxRedemptions()<1 || command.maxRedemptions()>1000 || command.lifetimeDays()<1 || command.lifetimeDays()>30
                || ("MEMBER_INVITATION".equals(command.kind()) && command.maxRedemptions()!=1)
                || (command.targetPrincipalId()!=null && command.maxRedemptions()!=1) || key==null || !key.matches("[A-Za-z0-9._:-]{8,128}")
                || (command.kind().equals("SCOPED_VISITOR")?command.grants().isEmpty():!command.grants().isEmpty())
                || (!command.serverEntitlements().isEmpty() && (!command.kind().equals("MEMBER_INVITATION") || command.reason()==null || command.reason().length()>512))
                || (command.serverEntitlements().isEmpty() && command.reason()!=null)) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
    private static String fingerprint(IssueCommand command) {
        try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(
                 (command.kind()+"|"+command.targetPrincipalId()+"|"+command.maxRedemptions()+"|"+command.lifetimeDays()
                          +command.grants().stream().map(g->"|"+g.capability()+":"+g.scopeId()+":"+g.expiresAt()).collect(java.util.stream.Collectors.joining())
                          +(command.serverEntitlements().isEmpty()?"":command.serverEntitlements().stream().map(g->"|MEMBER:"+g.serverId()+":"+g.expiresAt()+":"+g.expectedServerRevision()).collect(java.util.stream.Collectors.joining())+"|"+command.reason())).getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException();}
    }
}
