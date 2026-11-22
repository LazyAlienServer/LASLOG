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
import org.las.log.platform.profile.QqNumber;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit invitation entry. Queries happen before locks; exact SSO/domain facts are pinned at commit. */
public final class PlatformEntryService {
    public record EntryState(String relationship, UUID principalId, boolean administrator, String revision) { }
    public record Inspect(UUID invitationId,String kind,String state,Instant expiresAt,int remaining,boolean alreadyRedeemed,boolean alreadyMember,List<InvitationGrantService.View> grants,List<MemberInvitationOwner.Offer> memberServers,boolean qqRequired) { }
    public record Redeemed(UUID invitationId,String relationship,Instant redeemedAt,boolean repeated,List<UUID> entitlementIds) {
        public Redeemed(UUID invitationId,String relationship,Instant redeemedAt,boolean repeated){this(invitationId,relationship,redeemedAt,repeated,List.of());}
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
    private final InvitationSecrets secrets;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final TransactionTemplate auditTransaction;
    private final InvitationGrantService grants;
    private final org.las.log.identity.session.PasswordEvidenceCustody passwords;
    private final MemberInvitationOwner members;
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
        transaction=new TransactionTemplate(transactions);
        auditTransaction=new TransactionTemplate(transactions);
        auditTransaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.grants=grants;this.passwords=passwords;this.members=members;
    }
    public EntryState entry(EntryActor actor,String requestId) {
        return protectedOperation(actor,"ENTRY_STATE",null,requestId,()-> {
            var principal=mapper.findPrincipal(actor.issuer(),actor.subject());
            if(principal==null) return new EntryState("UNENTERED",null,false,null);
            checkPrincipal(principal);
            var profile=mapper.profile(principal.id());
            if(profile==null) return new EntryState("UNENTERED",null,false,null);
            checkProfile(profile);
            return new EntryState(relationship(profile),principal.id(),mapper.activeAdministrator(principal.id()),Long.toString(profile.revision()));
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
            boolean qqRequired=prior==null && memberInvite && !member && (profile==null || !mapper.hasContact(profile.id()));
            return new Inspect(id,invitation.kind(),effectiveState(invitation),invitation.expiresAt(),invitation.maximum()-invitation.redeemed(),prior!=null,
                    member && memberInvite,snapshot(invitation),memberOffers(invitation),qqRequired);
        });
    }
    public Redeemed redeem(EntryActor actor,String token,boolean confirmed,String requestId) {
        return redeem(actor,token,confirmed,List.of(),requestId);
    }
    public Redeemed redeem(EntryActor actor,String token,boolean confirmed,List<MemberInvitationOwner.Consent> consents,String requestId) {
        return redeem(actor,token,confirmed,consents,null,requestId);
    }
    public Redeemed redeem(EntryActor actor,String token,boolean confirmed,List<MemberInvitationOwner.Consent> consents,String qq,String requestId) {
        if(consents==null || consents.size()>10)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if(!confirmed) {recordFailure(actor,"INVITATION_REDEEM",null,requestId,"DENIED","INVALID_REQUEST");throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
        UUID id=reference(actor,token,"INVITATION_REDEEM",requestId);
        return protectedOperation(actor,"INVITATION_REDEEM",id,requestId,true,false,()-> {
            var invitation=verified(mapper.lockInvitation(id),token);
            // Stable principal insertion and all profile changes participate in this transaction.
            mapper.ensurePrincipal(new EntryMapper.Principal(org.las.log.api.BusinessIds.at(now()),actor.issuer(),actor.subject(),false));
            var principal=mapper.lockPrincipal(actor.issuer(),actor.subject());checkPrincipal(principal);
            var profile=mapper.profile(principal.id());checkProfile(profile);target(invitation,principal.id());
            boolean member="MEMBER_INVITATION".equals(invitation.kind());
            if(!member && qq!=null)throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            var prior=mapper.redemption(id,principal.id());
            if(prior!=null) return new Redeemed(id,prior.relationship(),prior.redeemedAt(),true,hasMemberOffers(invitation)?memberOwner().granted(id,principal.id()):List.of());
            if(profile!=null && profile.member() && member) {
                usable(invitation);return new Redeemed(id,"MEMBER",null,false);
            }
            usable(invitation);Instant now=now();String before=profile==null?"UNENTERED":relationship(profile);
            if(member && QqNumber.checked(qq)==null && (profile==null || !mapper.hasContact(principal.id())))
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            if(profile==null) require(mapper.insertProfile(principal.id(),now,member));
            else if(member) require(mapper.promote(principal.id()));
            if(member && qq!=null)require(mapper.saveContact(principal.id(),qq));
            String after=member?"MEMBER":profile==null?"VISITOR":relationship(profile);
            require(mapper.insertRedemption(new EntryMapper.Redemption(id,principal.id(),now,after)));
            boolean attached=hasMemberOffers(invitation);if(!attached && !consents.isEmpty())throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            var entitlementIds=attached?memberOwner().apply(actor,principal.id(),invitation,consents,requestId):List.<UUID>of();
            if(invitation.kind().equals("SCOPED_VISITOR")){requireGrants();grants.apply(actor,principal.id(),id,requestId);}
            require(mapper.incrementInvitation(id));
            UUID event=audit(actor,"INVITATION_REDEEM",id,"SUCCEEDED","REDEEMED",before,after,requestId,now);
            require(mapper.notify(event,principal.id(),"INVITATION_REDEEMED",now));
            if(!principal.id().equals(invitation.issuerId()))require(mapper.notify(event,invitation.issuerId(),"INVITATION_REDEEMED",now));
            if(invitation.kind().equals("SCOPED_VISITOR"))grants.recheck(id);
            if(attached)memberOwner().recheck(id,principal.id(),consents);
            usableTime(invitation); // do not accept deadline crossed during profile/audit/outbox SQL
            return new Redeemed(id,after,now,false,entitlementIds);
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
            return new Inspect(id,row.kind(),effectiveState(row),row.expiresAt(),row.maximum()-row.redeemed(),false,false,snapshot(row),memberOffers(row),false);
        });
    }
    public void revoke(EntryActor actor,UUID id,String requestId) {
        protectedOperation(actor,"INVITATION_REVOKE",id,requestId,()-> {
            administrator(actor);var row=mapper.lockInvitation(id);if(row==null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            if("REVOKED".equals(row.state())) return null;
            usable(row);require(mapper.revoke(id,now()));audit(actor,"INVITATION_REVOKE",id,"SUCCEEDED","REVOKED",null,null,requestId,now());return null;
        });
    }
    private <T>T protectedOperation(EntryActor actor,String action,UUID target,String requestId,Supplier<T> work) {
        return protectedOperation(actor,action,target,requestId,false,false,work);
    }
    private <T>T protectedOperation(EntryActor actor,String action,UUID target,String requestId,boolean exclusive,boolean recent,Supplier<T> work) {
        try {
            var observed=access.current(actor.subject());
            if(!observed.issuer().equals(actor.issuer())) throw new SsoStateUnavailableException();
            return access.withCurrent(observed,()->transaction.execute(status-> {
                if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                return sessions.withCurrentLogin(actor.login(),login-> {
                    if(!login.issuer().equals(actor.issuer()) || !login.subject().equals(actor.subject())) throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
                    if(mapper.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1) {
                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                    }
                    Supplier<T> command=()->{if(exclusive){if(!mapper.exclusiveGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
                        else if(!mapper.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return work.get();};
                    if(!recent)return command.get();if(passwords==null)throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    try{return passwords.withRecent(actor.login(),command);}catch(org.las.log.identity.session.SecurityStateException required){throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);}
                });
            }));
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
        checkPrincipal(principal);checkProfile(mapper.profile(principal.id()));
        org.las.log.authorization.PlatformAuthority.require("platform.invitation.manage",principal,mapper.profile(principal.id()),mapper.activeAdministrator(principal.id()));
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
