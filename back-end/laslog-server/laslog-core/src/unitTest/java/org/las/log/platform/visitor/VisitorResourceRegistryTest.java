package org.las.log.platform.visitor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;

class VisitorResourceRegistryTest {
    @Test void registryRequiresEveryInstalledOwnerExactlyOnceAndAbsentDomainsStayUnavailable(){
        var mapper=mock(VisitorMapper.class);when(mapper.domains()).thenReturn(List.of());var empty=new VisitorResourceRegistry(mapper,List.of());assertThat(empty.available(ScopeType.SERVER)).isFalse();assertThatThrownBy(()->empty.owner(ScopeType.SERVER)).isInstanceOf(ApiException.class);
        var owner=mock(VisitorResourceOwner.class);when(owner.type()).thenReturn(ScopeType.SERVER);assertThatThrownBy(()->new VisitorResourceRegistry(mapper,List.of(owner))).isInstanceOf(ApiException.class);
        when(mapper.domains()).thenReturn(List.of("SERVER"));assertThatThrownBy(()->new VisitorResourceRegistry(mapper,List.of())).isInstanceOf(ApiException.class);assertThatThrownBy(()->new VisitorResourceRegistry(mapper,List.of(owner,owner))).isInstanceOf(ApiException.class);
    }
    @Test void actualOwnerCannotReturnWrongScopeIdentityTypeOrUnboundedRevision(){
        var mapper=mock(VisitorMapper.class);when(mapper.domains()).thenReturn(List.of("SERVER"));var owner=mock(VisitorResourceOwner.class);when(owner.type()).thenReturn(ScopeType.SERVER);var registry=new VisitorResourceRegistry(mapper,List.of(owner));UUID id=UUID.randomUUID();
        when(owner.supports(VisitorCapability.SERVER_CONTENT_READ)).thenReturn(true);when(owner.assignmentScope(id,VisitorCapability.SERVER_CONTENT_READ)).thenReturn(new VisitorResourceOwner.Scope(ScopeType.SERVER,UUID.randomUUID(),"0",true));assertThatThrownBy(()->registry.scope(VisitorCapability.SERVER_CONTENT_READ,id)).isInstanceOf(ApiException.class);
        when(owner.assignmentScope(id,VisitorCapability.SERVER_CONTENT_READ)).thenReturn(new VisitorResourceOwner.Scope(ScopeType.POLL,id,"0",true));assertThatThrownBy(()->registry.scope(VisitorCapability.SERVER_CONTENT_READ,id)).isInstanceOf(ApiException.class);
        when(owner.assignmentScope(id,VisitorCapability.SERVER_CONTENT_READ)).thenReturn(new VisitorResourceOwner.Scope(ScopeType.SERVER,id,"9223372036854775808",true));assertThatThrownBy(()->registry.scope(VisitorCapability.SERVER_CONTENT_READ,id)).isInstanceOf(ApiException.class);
    }
    @Test void catalogHasExactlySevenSafeKeysAndNoRoleOrBaselineCanBeInserted(){
        assertThat(VisitorCapability.values()).hasSize(7);for(String key:new String[]{"platform.administrator.manage","profile.self.read","platform.content.read","*",null})assertThatThrownBy(()->VisitorCapability.from(key)).isInstanceOf(ApiException.class);
        assertThat(VisitorCapability.from("poll.vote").scopeType()).isEqualTo(ScopeType.POLL);
    }
    @Test void installedScopeNeverEnablesAnUnsupportedCapability(){
        var mapper=mock(VisitorMapper.class);when(mapper.domains()).thenReturn(List.of("SERVER"));var owner=mock(VisitorResourceOwner.class);when(owner.type()).thenReturn(ScopeType.SERVER);when(owner.supports(VisitorCapability.SERVER_ACCESS_QUALIFY)).thenReturn(true);var registry=new VisitorResourceRegistry(mapper,List.of(owner));assertThat(registry.available(VisitorCapability.SERVER_ACCESS_QUALIFY)).isTrue();assertThat(registry.available(VisitorCapability.SERVER_CONTENT_READ)).isFalse();assertThatThrownBy(()->registry.scope(VisitorCapability.SERVER_CONTENT_READ,UUID.randomUUID())).isInstanceOf(ApiException.class);verify(owner,never()).assignmentScope(any(),any());
    }
}
