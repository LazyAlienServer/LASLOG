package org.las.log.gateway.login;

import java.time.Instant;
import java.util.UUID;

/** W09-B implemented service DTOs. No browser identity, binding or target ALLOW is accepted here. */
public final class LoginProtocol {
    public record Hello(String exactName,int clientProtocol,int effectiveProtocol,String uuidSource,UUID declaredUuid) { }
    public record AttemptRequest(UUID operationId,UUID gatewayConnectionId,Hello hello) { }
    public record Decision(UUID operationId,UUID gatewayConnectionId,UUID attemptId,String exactName,String routingMethod,
                           String selectedMode,UUID expectedPremiumUuid,String decisionReason,Instant issuedAt,Instant expiresAt) { }
    public record Identity(UUID nativeHandle,long sequence,String mode,UUID uuid,String exactName) { }
    public record OutcomeRequest(UUID operationId,Identity identity) { }
    public record OutcomeReceipt(UUID operationId,UUID attemptId,UUID nativeHandle,long nativeSequence) { }
    public record Effective(UUID uuid,String exactName,String mode) { }
    public record RegistrationRequest(UUID operationId,UUID attemptId,Identity original,Effective effective) { }
    public record Registered(UUID operationId,UUID attemptId,UUID nativeHandle,UUID connectionId,String mode,
                             UUID effectiveUuid,String confirmationRequirement,String stateVersion) { }
    public record State(UUID operationId,UUID connectionId,UUID nativeHandle,String stateVersion,String state,
                        boolean offlineSessionReady,Instant expiresAt) { }
    public record EndRequest(UUID operationId,UUID nativeHandle,String reason) { }
    public record NativeEndRequest(UUID operationId,String reason,Long sequence,String kind,String outcome,String closeCause) { }
    public record EndReceipt(UUID operationId,UUID nativeHandle,UUID connectionId,String state) { }
    private LoginProtocol() { }
}
