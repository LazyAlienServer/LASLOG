package org.las.log.gateway.login;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.*;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.las.log.gateway.login.LoginProtocol.*;

/** Actual attempt/native-result/connection ownership. Identity confirmation never grants gameplay ALLOW. */
public final class GatewayLoginService {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(GatewayLoginService.class);
    private static final long MAX_SEQUENCE=9007199254740991L;
    private static final Set<String> FAILURES=Set.of("CLIENT_PROTOCOL_OR_CRYPTO_REJECTED","LOCAL_POLICY_DENIED","SESSION_TRANSPORT_ERROR",
        "SESSION_RESPONSE_INVALID","SESSION_JOIN_NOT_CONFIRMED","SESSION_SERVICE_RATE_LIMITED","SESSION_SERVICE_UNAVAILABLE");
    private final GatewayLoginMapper mapper;
    private final GatewayServiceIdentity gateways;
    private final OfficialNameProfiles profiles;
    private final GatewayLoginProperties policy;
    private final Clock clock;
    private final EntryMapper entry;
    private final TransactionTemplate transactions;
    private final ThreadLocal<Instant> observedTime=new ThreadLocal<>();
    private final org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings;
    private SsoAccessObservationService accountAccess;
    public void accountAccess(SsoAccessObservationService access){this.accountAccess=access;}
    private final org.las.log.time.GatewayTimeProofs timeProofs;
    public void currentTimeProofs(){timeProofs.current();}
    public void currentChallenge(UUID id){timeProofs.challenge(id);}
    public void currentAdmission(UUID id){timeProofs.admission(id);}
    public void currentAttempt(UUID id){timeProofs.attempt(id);}
    public void proofBefore(Instant deadline){timeProofs.before(deadline);}
    public GatewayLoginService(GatewayLoginMapper mapper,GatewayServiceIdentity gateways,OfficialNameProfiles profiles,
            GatewayLoginProperties policy,Clock clock,EntryMapper entry,PlatformTransactionManager transactions,org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings,org.las.log.time.GatewayTimeProofs timeProofs) {
        policy.validate();this.mapper=mapper;this.gateways=gateways;this.profiles=profiles;this.policy=policy;this.clock=clock;this.entry=entry;
        this.transactions=new TransactionTemplate(transactions);
        this.bindings=bindings;
        this.timeProofs=Objects.requireNonNull(timeProofs);
    }
    public Decision decide(GatewayServiceIdentity.Proof proof,AttemptRequest request) {
        hello(request);touch();String fingerprint=hash(request.toString());
        Attempt prepared=current(proof,()-> {
            key(proof,"ATTEMPT",request.operationId());
            currentTimeProofs();
            if(!mapper.lockKey("login-capacity:"+proof.gatewayId()))unavailable();
            mapper.ensureNative(proof.gatewayId(),request.gatewayConnectionId(),now());
            Native physical=mapper.lockNative(proof.gatewayId(),request.gatewayConnectionId());live(physical);
            var previous=mapper.byOperation(proof.gatewayId(),request.operationId());
            var tombstone=mapper.operation(proof.gatewayId(),"ATTEMPT",request.operationId());if(tombstone!=null && (previous==null || !tombstone.handle().equals(request.gatewayConnectionId())))conflict();
            if(previous!=null && (!previous.handle().equals(request.gatewayConnectionId()) || !previous.fingerprint().equals(fingerprint)))conflict();
            var row=mapper.byNative(proof.gatewayId(),request.gatewayConnectionId());
            if(row!=null) {
                if(!row.operation().equals(request.operationId()) || !row.fingerprint().equals(fingerprint))conflict();
                currentAttempt(row.id());
                until(row.expiresAt());if(row.state().equals("ENDED"))ended();return row;
            }
            if(mapper.openCount(proof.gatewayId(),now())>=policy.maximumOpenConnections())unavailable();
            Instant time=now();Hello input=request.hello();
            row=new Attempt(BusinessIds.at(time),proof.gatewayId(),request.gatewayConnectionId(),request.operationId(),fingerprint,input.exactName(),input.exactName().toLowerCase(Locale.ROOT),
                input.clientProtocol(),input.effectiveProtocol(),input.uuidSource(),input.declaredUuid(),"ROUTING",input.uuidSource().equals("CLIENT")?"UUID_HINT":"LEGACY_NAME",null,null,null,null,null,null,null,null,null,time,time.plus(policy.attemptValidity()));
            require(mapper.insertAttempt(row));require(mapper.insertOperation(row.gateway(),"ATTEMPT",row.operation(),row.handle(),row.id()));return row;
        });
        if(!prepared.state().equals("ROUTING"))return current(proof,()->{currentAttempt(prepared.id());live(mapper.lockNative(proof.gatewayId(),prepared.handle()));until(prepared.expiresAt());routeCurrent(prepared);return decision(prepared);});
        // Known legacy state can decide without external I/O. Rechecked again after every lookup.
        Decision known=current(proof,()->tryDecide(prepared,null));if(known!=null)return known;
        OfficialNameProfiles.Evidence evidence=null;ApiException failure=null;
        try {evidence=profiles.lookup(prepared.name());} catch(ApiException unavailable){failure=unavailable;}
        final var observed=evidence;final var lookupFailure=failure;
        return current(proof,()-> {
            Decision selected=tryDecide(prepared,observed);
            if(selected!=null)return selected;
            if(lookupFailure!=null)throw lookupFailure;
            throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);
        });
    }
    private Decision tryDecide(Attempt prepared,OfficialNameProfiles.Evidence profile) {
        live(mapper.lockNative(prepared.gateway(),prepared.handle()));Attempt row=mapper.attempt(prepared.id());until(row.expiresAt());
        currentAttempt(row.id());
        if(row.state().equals("ENDED"))ended();if(!row.state().equals("ROUTING"))return decision(row);
        String mode=null,reason=null;UUID expected=null,window=null;Long generation=null;Instant expiry=row.expiresAt();
        if(row.method().equals("LEGACY_NAME")) {
            nameLock(row.nameKey());var route=mapper.route(row.nameKey());var retry=mapper.window(row.nameKey());
            if(route!=null) {mode=route.mode();generation=route.generation();reason="LEGACY_ROUTE";}
            else if(retry!=null && now().isBefore(retry.expiresAt())) {mode="OFFLINE";window=retry.id();expiry=min(expiry,retry.expiresAt());reason="LEGACY_RETRY_WINDOW";}
        }
        if(mode==null) {
            if(profile==null)return null;
            untilProfile(profile.expiresAt());expiry=min(expiry,profile.expiresAt());
            if(row.method().equals("UUID_HINT")) {
                if(profile.status().equals("FOUND") && profile.profileUuid().equals(row.declared())) {mode="PREMIUM";expected=profile.profileUuid();reason="UUID_PROFILE_MATCH";}
                else {mode="OFFLINE";reason=profile.status().equals("ABSENT")?"PROFILE_ABSENT":"UUID_PROFILE_MISMATCH";}
            } else {mode=profile.status().equals("FOUND")?"PREMIUM":"OFFLINE";reason=profile.status().equals("FOUND")?"LEGACY_PROFILE_PRESENT":"PROFILE_ABSENT";}
        }
        var selected=new Attempt(row.id(),row.gateway(),row.handle(),row.operation(),row.fingerprint(),row.name(),row.nameKey(),row.clientProtocol(),row.effectiveProtocol(),row.source(),row.declared(),
            "DECIDED",row.method(),mode,expected,reason,generation,window,profile==null?null:profile.id(),profile==null?null:profile.profileUuid(),profile==null?null:profile.status(),profile==null?null:profile.expiresAt(),row.issuedAt(),expiry);
        until(expiry);require(mapper.decide(selected));until(expiry);routeCurrent(selected);return decision(selected);
    }
    public OutcomeReceipt outcome(GatewayServiceIdentity.Proof proof,UUID attemptId,OutcomeRequest request) {
        if(request==null || request.operationId()==null || request.identity()==null)invalid();Identity identity=request.identity();identity(identity);touch();
        Attempt found=ownedAttempt(proof,attemptId);if(!identity.nativeHandle().equals(found.handle()))mismatch();String fingerprint=hash(request.toString());
        return current(proof,()-> {
            key(proof,"OUTCOME",request.operationId());Native physical=mapper.lockNative(proof.gatewayId(),found.handle());Attempt row=ownedAttempt(proof,attemptId);
            var receipt=receipt(proof,"OUTCOME",request.operationId(),fingerprint,found.handle());
            if(receipt!=null)return new OutcomeReceipt(request.operationId(),receipt.resource(),receipt.handle(),receipt.sequence());
            validateIdentity(row,identity);var previous=mapper.result(row.gateway(),row.handle());
            if(previous!=null) {
                if(!same(previous,identity))mismatch();
            } else {
                live(physical);until(row.expiresAt());routeCurrent(row);
                currentAttempt(row.id());
                if(!row.state().equals("DECIDED"))mismatch();
                require(mapper.insertObservation(new Observation(BusinessIds.at(now()),row.gateway(),row.handle(),identity.sequence(),"RESULT",identity.mode().equals("PREMIUM")?"SESSION_VERIFIED":"OFFLINE_ESTABLISHED",identity.mode(),identity.uuid(),identity.exactName(),null,now())));
                require(mapper.established(row.id()));
            }
            save(proof,"OUTCOME",request.operationId(),row.handle(),row.id(),identity.sequence(),fingerprint);
            if(previous==null){until(row.expiresAt());routeCurrent(row);}
            return new OutcomeReceipt(request.operationId(),row.id(),row.handle(),identity.sequence());
        });
    }
    public Registered register(GatewayServiceIdentity.Proof proof,RegistrationRequest request) {
        if(request==null || request.operationId()==null || request.attemptId()==null || request.original()==null || request.effective()==null)invalid();identity(request.original());
        return withObservedTime(()->registerObserved(proof,request));
    }
    private Registered registerObserved(GatewayServiceIdentity.Proof proof,RegistrationRequest request) {
        Attempt found=ownedAttempt(proof,request.attemptId());String fingerprint=hash(request.toString());
        // Observe only immutable accepted native evidence / the already confirmed owner, never game-supplied human identity.
        var existing=mapper.connectionByNative(found.gateway(),found.handle());
        SsoAccessObservation observation=confirmedObservation(existing);
        if(observation==null && "PREMIUM".equals(found.mode()) && (found.method().equals("UUID_HINT") || found.routeGeneration()!=null)){
            var original=mapper.result(found.gateway(),found.handle());
            var link=original==null?null:bindings.active(original.mode(),original.uuid());
            if(link!=null)observation=accountObservation(link.principal());
        }
        final var observed=observation;
        java.util.function.Supplier<Registered> command=()->gateways.withCurrent(proof,null,()-> {
            key(proof,"REGISTER",request.operationId());live(mapper.lockNative(proof.gatewayId(),found.handle()));Attempt row=ownedAttempt(proof,found.id());
            until(row.expiresAt());var original=mapper.result(row.gateway(),row.handle());
            if(original==null || !same(original,request.original()) || !found.handle().equals(request.original().nativeHandle())
                || !Objects.equals(original.uuid(),request.effective().uuid()) || !Objects.equals(original.name(),request.effective().exactName()) || !Objects.equals(original.mode(),request.effective().mode()))mismatch();
            var previous=mapper.connectionByNative(row.gateway(),row.handle());
            if(previous!=null) {if(!previous.operation().equals(request.operationId()) || !previous.fingerprint().equals(fingerprint))conflict();if(previous.state().equals("ENDED") || previous.pendingConfirmationExpired(now()))ended();
                if(previous.state().equals("IDENTITY_CONFIRMED"))confirmedCurrent(previous,observed);else routeCurrent(row);
                until(row.expiresAt());return registered(previous);}
            routeCurrent(row);
            currentAttempt(row.id());
            if(mapper.connectionByOperation(row.gateway(),request.operationId())!=null)conflict();
            if(mapper.operation(row.gateway(),"REGISTER",request.operationId())!=null)conflict();
            if(!row.state().equals("ESTABLISHED"))mismatch();
            if(!mapper.lockKey("minecraft-identity:"+original.mode()+":"+original.uuid()))unavailable();var link=bindings.active(original.mode(),original.uuid());
            if(original.mode().equals("PREMIUM")){var cutoff=bindings.latestPremiumRelease(original.uuid());if(cutoff!=null && !row.issuedAt().isAfter(cutoff))throw new ApiException(ApiErrorCode.STATE_CONFLICT);}
            boolean direct=link!=null && original.mode().equals("PREMIUM") && (row.method().equals("UUID_HINT") || row.routeGeneration()!=null);
            String confirmation=link==null?"BIND_IDENTITY":original.mode().equals("OFFLINE")?"CONFIRM_OFFLINE_CONNECTION":row.method().equals("LEGACY_NAME") && row.routeGeneration()==null?"CONFIRM_LEGACY_ROUTE_OWNER":"NONE";
            Instant time=now();var connection=new Connection(BusinessIds.at(time),row.gateway(),row.handle(),row.id(),request.operationId(),fingerprint,original.mode(),original.uuid(),original.name(),
                confirmation,"AWAITING_CONFIRMATION",1,time,time.plus(policy.pendingConnectionValidity()),null);
            require(mapper.insertConnection(connection));require(mapper.insertOperation(row.gateway(),"REGISTER",request.operationId(),row.handle(),connection.id()));require(mapper.registered(row.id()));until(row.expiresAt());routeCurrent(row);
            if(direct){
                if(observed==null || observed.state().decision()!=SsoAccessState.Decision.ALLOWED || !bindings.eligiblePrincipal(link.principal(),observed.issuer(),observed.subject()))throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                require(bindings.confirmConnection(connection.id(),link.id(),link.principal(),row.routeGeneration(),observed.state().stateEpoch(),time));
                until(row.expiresAt());var confirmed=mapper.connection(connection.id());confirmedCurrent(confirmed,observed);until(row.expiresAt());
                return registered(confirmed);
            }
            return registered(connection);
        });
        return observed==null?command.get():accountAccess.withCurrent(observed,command);
    }
    public State read(GatewayServiceIdentity.Proof proof,UUID connectionId,UUID operation) {
        if(operation==null)invalid();return withObservedTime(()->{
            Connection found=ownedConnection(proof,connectionId);var observed=confirmedObservation(found);
            java.util.function.Supplier<State> command=()->gateways.withCurrent(proof,null,()-> {
                Native nativeRow=mapper.lockNative(proof.gatewayId(),found.handle());Connection current=ownedConnection(proof,connectionId);
                if(nativeRow.endedAt()!=null || current.pendingConfirmationExpired(now()))end(proof.gatewayId(),found.handle(),nativeRow.endedAt()==null?"PENDING_CONNECTION_EXPIRED":nativeRow.reason());
                current=ownedConnection(proof,connectionId);
                if(current.state().equals("IDENTITY_CONFIRMED"))confirmedCurrent(current,observed);
                return new State(operation,current.id(),current.handle(),Long.toString(current.version()),current.state(),current.mode().equals("OFFLINE") && current.state().equals("IDENTITY_CONFIRMED"),current.expiresAt());
            });
            return observed==null?command.get():accountAccess.withCurrent(observed,command);
        });
    }
    private SsoAccessObservation confirmedObservation(Connection connection) {
        if(connection==null || !connection.state().equals("IDENTITY_CONFIRMED"))return null;
        var binding=bindings.connectionBinding(connection.id());
        if(binding==null || binding.principal()==null)throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        return accountObservation(binding.principal());
    }
    private SsoAccessObservation accountObservation(UUID principalId) {
        var principal=bindings.principal(principalId);
        if(principal==null || accountAccess==null)throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        var observation=accountAccess.current(principal.subject());
        if(!observation.issuer().equals(principal.issuer()))throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        return observation;
    }
    private void confirmedCurrent(Connection connection,SsoAccessObservation observation) {
        var binding=bindings.connectionBinding(connection.id());
        if(observation==null || binding==null || observation.state().decision()!=SsoAccessState.Decision.ALLOWED
            || !bindings.eligiblePrincipal(binding.principal(),observation.issuer(),observation.subject())
            || !bindings.currentConfirmed(connection.id(),now()))throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        var attempt=mapper.attempt(connection.attempt());
        if(attempt==null)ended();
        if(attempt.method().equals("LEGACY_NAME")){nameLock(attempt.nameKey());mapper.route(attempt.nameKey());}
        if(!bindings.confirmedRouteCurrent(connection.id()))throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
    public EndReceipt endConnection(GatewayServiceIdentity.Proof proof,UUID connectionId,EndRequest request) {
        if(request==null || request.operationId()==null || request.nativeHandle()==null)invalid();reason(request.reason());String fingerprint=hash(request.toString());Instant captured=safetyTime();
        Connection found=ownedConnection(proof,connectionId);if(!found.handle().equals(request.nativeHandle()))mismatch();
        return current(proof,()-> {
            key(proof,"CONNECTION_END",request.operationId());mapper.lockNative(proof.gatewayId(),found.handle());
            var previous=safetyReceipt(proof,"CONNECTION_END",request.operationId(),fingerprint,found.handle(),captured);
            if(previous==null){endAt(proof.gatewayId(),found.handle(),request.reason().equals("NATIVE_CHANNEL_CLOSED")?"CONNECTION_END_REPORTED":request.reason(),captured);saveAt(proof,"CONNECTION_END",request.operationId(),found.handle(),found.id(),null,fingerprint,captured);}
            return new EndReceipt(request.operationId(),found.handle(),found.id(),"ENDED");
        });
    }
    /** Safe before attempt creation: a terminal handle tombstone makes delayed creates/registers impossible. */
    public record PhysicalClosure(UUID nativeHandle,String state,Instant acceptedAt){ }
    public PhysicalClosure physicalClosure(GatewayServiceIdentity.Proof proof,UUID handle){if(handle==null)invalid();return current(proof,()->{var time=mapper.physicalClosure(proof.gatewayId(),handle);return new PhysicalClosure(handle,time==null?"UNKNOWN":"PHYSICAL_CLOSED",time);});}
    private record RetryTicket(Attempt attempt,Instant received,UUID process) { }
    public EndReceipt endNative(GatewayServiceIdentity.Proof proof,UUID handle,NativeEndRequest request) {
        if(handle==null || request==null || request.operationId()==null)invalid();reason(request.reason());nativeEvent(request);String fingerprint=hash(request.toString());Instant captured=safetyTime();
        RetryTicket[] ticket=new RetryTicket[1];EndReceipt accepted=current(proof,()-> {
            key(proof,"NATIVE_END",request.operationId());mapper.ensureNative(proof.gatewayId(),handle,captured);Native physical=mapper.lockNative(proof.gatewayId(),handle);
            var previous=safetyReceipt(proof,"NATIVE_END",request.operationId(),fingerprint,handle,captured);
            if(previous!=null)return new EndReceipt(request.operationId(),handle,previous.resource(),"ENDED");
            if((request.reason().equals("NATIVE_CHANNEL_CLOSED") && request.sequence()==null) || "CLOSED".equals(request.kind())){
                mapper.recordPhysicalClosure(proof.gatewayId(),handle,captured);if(mapper.physicalClosure(proof.gatewayId(),handle)==null)unavailable();
            }
            if(request.sequence()!=null && (physical.endedAt()==null || captured.isBefore(physical.endedAt().plusSeconds(90L*86400)))) {
                var sameKind=mapper.byKind(proof.gatewayId(),handle,request.kind());if(sameKind!=null && sameKind.sequence()!=request.sequence())mismatch();
                var result=mapper.result(proof.gatewayId(),handle);if(request.kind().equals("CLOSED") && result!=null && !result.outcome().equals(request.outcome()))mismatch();
                var observation=mapper.observation(proof.gatewayId(),handle,request.sequence());
                if(observation!=null) {if(!observation.kind().equals(request.kind()) || !observation.outcome().equals(request.outcome()) || !Objects.equals(observation.cause(),request.closeCause()))mismatch();}
                else {require(mapper.insertObservation(new Observation(BusinessIds.at(captured),proof.gatewayId(),handle,request.sequence(),request.kind(),request.outcome(),null,null,null,request.closeCause(),captured)));if(request.kind().equals("RESULT") && request.outcome().equals("SESSION_JOIN_NOT_CONFIRMED")){var attempt=mapper.byNative(proof.gatewayId(),handle);if(attempt!=null && attempt.state().equals("DECIDED") && attempt.method().equals("LEGACY_NAME") && "PREMIUM".equals(attempt.mode()) && attempt.routeGeneration()==null && attempt.window()==null)ticket[0]=new RetryTicket(attempt,captured,timeProofs.generation());}}
            }
            endAt(proof.gatewayId(),handle,request.reason(),captured);Connection connection=mapper.connectionByNative(proof.gatewayId(),handle);
            UUID id=connection==null?null:connection.id();saveAt(proof,"NATIVE_END",request.operationId(),handle,id,request.sequence(),fingerprint,captured);
            return new EndReceipt(request.operationId(),handle,id,"ENDED");
        });
        if(ticket[0]!=null)openRetry(proof,ticket[0]);return accepted;
    }
    /** Enabling proof is deliberately a separate transaction after terminal safety capture committed. */
    private void openRetry(GatewayServiceIdentity.Proof proof,RetryTicket ticket){
        try {gateways.withCurrent(proof,null,()->{
            Attempt original=ticket.attempt();if(!timeProofs.generation().equals(ticket.process()))return null;
            if(mapper.lockNative(original.gateway(),original.handle())==null)return null;var current=mapper.byNative(original.gateway(),original.handle());var fact=mapper.result(original.gateway(),original.handle());
            if(current==null || !current.id().equals(original.id()) || !current.state().equals("ENDED") || fact==null || !fact.kind().equals("RESULT") || !fact.outcome().equals("SESSION_JOIN_NOT_CONFIRMED") || fact.sequence()!=1 || !fact.time().equals(ticket.received()))return null;
            currentAttempt(original.id());Instant until=ticket.received().plusSeconds(300);if(original.issuedAt().isAfter(ticket.received()))return null;
            nameLock(original.nameKey());Instant at=now();if(!at.isBefore(original.expiresAt()) || !at.isBefore(until) || mapper.route(original.nameKey())!=null || !bindings.legacyAttemptCurrent(original.id()))return null;
            var window=mapper.window(original.nameKey());if(window!=null && at.isBefore(window.expiresAt()))return null;Instant floor=mapper.retryHistory(original.nameKey());if(floor!=null && (!original.issuedAt().isAfter(floor) || !ticket.received().isAfter(floor)))return null;
            proofBefore(original.expiresAt());proofBefore(until);UUID id=BusinessIds.at(ticket.received());require(mapper.retryHistoryInsert(original.nameKey(),until));require(mapper.retryWindowInsert(original.nameKey(),id,ticket.received(),until));return null;
        });}catch(ApiException ineligible){if(ineligible.code()!=ApiErrorCode.ATTEMPT_EXPIRED && ineligible.code()!=ApiErrorCode.STATE_CONFLICT)LOG.warn("Gateway retry-window enabling is unavailable");}catch(RuntimeException unavailable){LOG.warn("Gateway retry-window enabling is unavailable");}finally{observedTime.remove();}
    }
    /** Owning bounded maintenance; expiry is a DB state, never invented physical disconnect evidence. */
    public int maintain(int limit) {
        if(limit<1 || limit>100)invalid();touch();try{return maintainRows(limit);}finally{flushTime();}
    }
    private int maintainRows(int limit) {
        int count=0;
        for(Native candidate:mapper.expired(now(),limit))count+=transactions.execute(status->{gate();var current=mapper.lockNative(candidate.gateway(),candidate.handle());if(current.endedAt()!=null)return 0;
            var connection=mapper.connectionByNative(current.gateway(),current.handle());
            if(connection!=null) {
                if(!connection.pendingConfirmationExpired(now()))return 0;
            } else {
                var attempt=mapper.byNative(current.gateway(),current.handle());
                if(attempt==null || now().isBefore(attempt.expiresAt()))return 0;
            }
            end(current.gateway(),current.handle(),"REGISTRATION_EXPIRED");return 1;});
        for(Native candidate:mapper.privateExpired(now().minusSeconds(90L*86400),limit))count+=transactions.execute(status->{gate();var current=mapper.lockNative(candidate.gateway(),candidate.handle());
            if(current.endedAt()==null || now().isBefore(current.endedAt().plusSeconds(90L*86400)))return 0;
            require(mapper.preparePrivatePurge(current.gateway(),current.handle(),now()));
            mapper.deleteAdmissionDetails(current.gateway(),current.handle());
            mapper.deleteConnection(current.gateway(),current.handle());mapper.deleteAttempt(current.gateway(),current.handle());mapper.deleteObservations(current.gateway(),current.handle());
            if(mapper.connectionByNative(current.gateway(),current.handle())!=null || mapper.byNative(current.gateway(),current.handle())!=null || mapper.observationCount(current.gateway(),current.handle())!=0
                || now().isBefore(current.endedAt().plusSeconds(90L*86400)))unavailable();require(mapper.finishPrivatePurge(current.gateway(),current.handle()));return 1;});
        count+=transactions.execute(status->{Instant time=now();int erased=mapper.purgeReceiptFingerprints(time,limit);erased+=bindings.expiredChallenges(time,limit);if(now().isBefore(time))unavailable();return erased;});
        return count;
    }
    private void end(UUID gateway,UUID handle,String reason) {
        mapper.endNative(gateway,handle,reason,now());mapper.endConnections(gateway,handle,now());mapper.endAttempts(gateway,handle);
        var nativeRow=mapper.lockNative(gateway,handle);var attempt=mapper.byNative(gateway,handle);var connection=mapper.connectionByNative(gateway,handle);
        if(nativeRow==null || nativeRow.endedAt()==null || (attempt!=null && !attempt.state().equals("ENDED")) || (connection!=null && !connection.state().equals("ENDED")))unavailable();
    }
    private Attempt ownedAttempt(GatewayServiceIdentity.Proof proof,UUID id) {var row=mapper.attempt(id);if(row==null || !row.gateway().equals(proof.gatewayId()))missing();return row;}
    private Connection ownedConnection(GatewayServiceIdentity.Proof proof,UUID id) {var row=mapper.connection(id);if(row==null || !row.gateway().equals(proof.gatewayId()))missing();return row;}
    private void routeCurrent(Attempt row) {
        if(!row.method().equals("LEGACY_NAME"))return;nameLock(row.nameKey());var route=mapper.route(row.nameKey());
        if(!bindings.legacyAttemptCurrent(row.id()))stale();
        if(row.routeGeneration()!=null) {if(route==null || route.generation()!=row.routeGeneration() || !route.mode().equals(row.mode()))stale();}
        else if(route!=null)stale();
        if(row.window()!=null){var window=mapper.window(row.nameKey());if(window==null || !window.id().equals(row.window()) || !now().isBefore(window.expiresAt()))stale();}
    }
    private void validateIdentity(Attempt row,Identity identity) {
        if(row.mode()==null || !row.mode().equals(identity.mode()) || !row.handle().equals(identity.nativeHandle()))mismatch();
        if(identity.mode().equals("OFFLINE")) {if(!row.name().equals(identity.exactName()) || !offline(row.name()).equals(identity.uuid()))mismatch();}
        else if(!row.name().equalsIgnoreCase(identity.exactName()) || (row.expected()!=null && !row.expected().equals(identity.uuid())))mismatch();
    }
    private static boolean same(Observation original,Identity identity) {return original.kind().equals("RESULT") && original.sequence()==identity.sequence() && Objects.equals(original.mode(),identity.mode()) && Objects.equals(original.uuid(),identity.uuid()) && Objects.equals(original.name(),identity.exactName());}
    private Receipt receipt(GatewayServiceIdentity.Proof proof,String operation,UUID id,String fingerprint,UUID handle) {
        var row=mapper.receipt(proof.gatewayId(),operation,id);if(row!=null && (!now().isBefore(row.expiresAt()) || !Objects.equals(row.fingerprint(),fingerprint) || !row.handle().equals(handle)))conflict();return row;
    }
    private void save(GatewayServiceIdentity.Proof proof,String operation,UUID id,UUID handle,UUID resource,Long sequence,String fingerprint) {Instant time=now();require(mapper.receiptInsert(BusinessIds.at(time),proof.gatewayId(),operation,id,handle,resource,sequence,fingerprint,time,time.plusSeconds(86400)));}
    private void key(GatewayServiceIdentity.Proof proof,String operation,UUID id) {if(!mapper.lockKey("gateway-login:"+proof.gatewayId()+":"+operation+":"+id))unavailable();}
    private void nameLock(String name) {if(!mapper.lockKey("minecraft-route:"+name))unavailable();}
    private void gate() {if(!entry.shareGate())unavailable();}
    /** Persist observed time in a short independent commit BEFORE owning locks/network work. */
    private void touch(){
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())unavailable();
        observedTime.remove();
        transactions.execute(status->{Instant high=mapper.lockClock();Instant time=now();if(high==null || time.isBefore(high))unavailable();require(mapper.advanceClock(time));return null;});
    }
    private <T>T current(GatewayServiceIdentity.Proof proof,java.util.function.Supplier<T> work){
        try{return gateways.withCurrent(proof,null,work);}finally{flushTime();}
    }
    public <T>T withObservedTime(java.util.function.Supplier<T> work){touch();try{return work.get();}finally{flushTime();}}
    public Instant observedNow(){return now();}
    private Instant safetyTime(){return timeProofs.safetyTime().truncatedTo(ChronoUnit.MICROS);}
    private Receipt safetyReceipt(GatewayServiceIdentity.Proof proof,String operation,UUID id,String fingerprint,UUID handle,Instant time){var row=mapper.receipt(proof.gatewayId(),operation,id);if(row!=null && (!time.isBefore(row.expiresAt()) || !Objects.equals(row.fingerprint(),fingerprint) || !row.handle().equals(handle)))conflict();return row;}
    private void saveAt(GatewayServiceIdentity.Proof proof,String operation,UUID id,UUID handle,UUID resource,Long sequence,String fingerprint,Instant time){require(mapper.receiptInsert(BusinessIds.at(time),proof.gatewayId(),operation,id,handle,resource,sequence,fingerprint,time,time.plusSeconds(86400)));}
    private void endAt(UUID gateway,UUID handle,String reason,Instant time){mapper.endNative(gateway,handle,reason,time);mapper.endConnections(gateway,handle,time);mapper.endAttempts(gateway,handle);var nativeRow=mapper.lockNative(gateway,handle);var attempt=mapper.byNative(gateway,handle);var connection=mapper.connectionByNative(gateway,handle);if(nativeRow==null || nativeRow.endedAt()==null || (attempt!=null && !attempt.state().equals("ENDED")) || (connection!=null && !connection.state().equals("ENDED")))unavailable();}
    /** Run only after owning transactions released their locks/connections, including rolled-back expiry checks. */
    private void flushTime(){
        Instant observed=observedTime.get();observedTime.remove();if(observed==null)return;
        transactions.execute(status->{Instant high=mapper.lockClock();if(high==null)unavailable();require(mapper.advanceClock(high.isAfter(observed)?high:observed));return null;});
    }
    private static Decision decision(Attempt row) {return new Decision(row.operation(),row.handle(),row.id(),row.name(),row.method(),row.mode(),row.expected(),row.reason(),row.issuedAt(),row.expiresAt());}
    private static Registered registered(Connection row) {return new Registered(row.operation(),row.attempt(),row.handle(),row.id(),row.mode(),row.uuid(),row.requirement(),Long.toString(row.version()));}
    private static void hello(AttemptRequest request) {if(request==null || request.operationId()==null || request.gatewayConnectionId()==null || request.hello()==null)invalid();Hello hello=request.hello();
        if(hello.exactName()==null || !hello.exactName().matches("[A-Za-z0-9_]{1,16}") || hello.clientProtocol()<1 || hello.effectiveProtocol()<1)invalid();
        if(hello.uuidSource()==null || !Set.of("CLIENT","ABSENT").contains(hello.uuidSource()))throw new ApiException(ApiErrorCode.UUID_SOURCE_UNSUPPORTED);
        if((hello.clientProtocol()<760 && hello.uuidSource().equals("CLIENT")) || (hello.clientProtocol()>=764 && hello.uuidSource().equals("ABSENT")))throw new ApiException(ApiErrorCode.UUID_SOURCE_UNSUPPORTED);
        if(hello.uuidSource().equals("CLIENT")!=(hello.declaredUuid()!=null))invalid();}
    private static void identity(Identity identity) {if(identity.nativeHandle()==null || identity.uuid()==null || identity.exactName()==null || !identity.exactName().matches("[A-Za-z0-9_]{1,16}") || identity.mode()==null || !Set.of("PREMIUM","OFFLINE").contains(identity.mode()) || identity.sequence()!=1)invalid();}
    private static void nativeEvent(NativeEndRequest request) {
        if(request.sequence()==null){if(request.kind()!=null || request.outcome()!=null || request.closeCause()!=null)invalid();return;}
        if(request.sequence()<1 || request.sequence()>MAX_SEQUENCE || request.kind()==null || request.outcome()==null)invalid();
        if(request.kind().equals("RESULT")){if(request.sequence()!=1 || !FAILURES.contains(request.outcome()) || request.closeCause()!=null)invalid();}
        else if(request.kind().equals("CLOSED")){if(request.sequence()!=(request.outcome().equals("PENDING")?1:2) || !(FAILURES.contains(request.outcome()) || Set.of("PENDING","SESSION_VERIFIED","OFFLINE_ESTABLISHED").contains(request.outcome())) || request.closeCause()==null)invalid();reason(request.closeCause());}
        else invalid();
    }
    private static void reason(String reason) {if(reason==null || !reason.matches("[A-Z0-9_]{1,64}"))invalid();}
    public static UUID offline(String name) {return UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8));}
    private static String hash(String value) {try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private Instant now() {Instant current=clock.instant().truncatedTo(ChronoUnit.MICROS);Instant previous=observedTime.get();if(previous==null || previous.isBefore(current))observedTime.set(current);return current;}
    private void until(Instant time) {if(!now().isBefore(time))throw new ApiException(ApiErrorCode.ATTEMPT_EXPIRED);proofBefore(time);}
    private void untilProfile(Instant time) {if(!now().isBefore(time))throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);proofBefore(time);}
    private static Instant min(Instant a,Instant b) {return a.isBefore(b)?a:b;}
    private static void live(Native physical) {if(physical==null || physical.endedAt()!=null)ended();}
    private static void require(int rows) {if(rows!=1)unavailable();}
    private static void invalid() {throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private static void mismatch() {throw new ApiException(ApiErrorCode.IDENTITY_EVIDENCE_MISMATCH);}
    private static void conflict() {throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);}
    private static void stale() {throw new ApiException(ApiErrorCode.STATE_CONFLICT);}
    private static void ended() {throw new ApiException(ApiErrorCode.CONNECTION_ENDED);}
    private static void missing() {throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);}
    private static void unavailable() {throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
