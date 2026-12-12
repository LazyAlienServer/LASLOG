package org.las.log.gateway.binding;

import java.time.Instant;
import java.util.UUID;

public final class BindingProtocol {
    public record IssueRequest(UUID operationId,UUID replaceChallengeId){ }
    public record Offer(UUID operationId,UUID connectionId,UUID challengeId,String purpose,String mode,String exactName,Instant expiresAt,String confirmationUrl,String secretDelivery){
        @Override public String toString(){return "MinecraftChallengeOffer[secret=REDACTED]";}
    }
    public record Inspect(UUID challengeId,String purpose,String mode,String exactName,Instant expiresAt,String bindingStatus,String routeEffect){ }
    public record Confirmed(UUID challengeId,String bindingStatus,String connectionState,UUID linkId,boolean repeated){ }
    private BindingProtocol(){ }
}
