package org.las.log.gateway.source;

import java.util.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.las.log.identity.session.*;

@ConfigurationProperties("laslog.gateway.source")
public record NetworkSourceProperties(boolean enabled,Map<UUID,Authority> authorities,String activeKeyId,Map<String,String> keys) {
    public record Authority(String authorityId,String provenance,Set<String> socketPeers) {
        public Authority { if("DIRECT".equals(provenance) && socketPeers==null)socketPeers=Set.of();else if(socketPeers!=null)socketPeers=Set.copyOf(socketPeers); }
    }
    public void validate() {
        if(!enabled)return;
        if(authorities==null || authorities.isEmpty() || authorities.size()>1000)throw new IllegalStateException("Source authorities require explicit gateway configuration");
        authorities.forEach((gateway,authority)->{
            if(gateway==null || authority==null || authority.authorityId()==null || !authority.authorityId().matches("[A-Za-z0-9._-]{1,64}") || !Set.of("DIRECT","TRUSTED_PROXY").contains(authority.provenance()) || authority.socketPeers()==null || authority.socketPeers().size()>256 || (authority.provenance().equals("TRUSTED_PROXY")&&authority.socketPeers().isEmpty()))throw new IllegalStateException("Invalid source authority configuration");
            authority.socketPeers().forEach(SourceAddress::canonical);
        });
        cipher();
    }
    public TokenSnapshotCipher cipher(){return new SecurityStateProperties(true,activeKeyId,keys).cipher();}
    public Authority authority(UUID gateway,String id,String provenance,String socket,String player){
        Authority a=authorities==null?null:authorities.get(gateway);
        if(a==null || !a.authorityId().equals(id) || !a.provenance().equals(provenance))throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.ACCESS_DENIED);
        if(provenance.equals("DIRECT")){if(!socket.equals(player))throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.INVALID_REQUEST);}
        else if(socket.equals(player) || a.socketPeers().stream().map(SourceAddress::canonical).noneMatch(socket::equals))throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.ACCESS_DENIED);
        return a;
    }
    @Override public String toString(){return "NetworkSourceProperties[enabled="+enabled+", authorities=REDACTED, keys=REDACTED]";}
}
