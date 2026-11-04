package org.las.log.authorization;

import java.util.*;
import org.las.log.api.*;

public final class DomainAuthorityRegistry {
    private final Map<String,DomainAuthority> owners;
    public DomainAuthorityRegistry(List<DomainAuthority> supplied){var map=new HashMap<String,DomainAuthority>();for(var owner:supplied){if(owner==null || owner.capabilities()==null || owner.capabilities().isEmpty())unavailable();
        for(String key:owner.capabilities()){if(!CapabilityCatalog.require(key).path().name().startsWith("SERVER_") || map.putIfAbsent(key,owner)!=null)unavailable();}}
        owners=Map.copyOf(map);}
    public boolean available(String key){return owners.containsKey(key);}
    public DomainAuthority owner(String key){var owner=owners.get(key);if(owner==null)unavailable();return owner;}
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
