package org.las.log.platform.governance;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;

class PlatformResponsibilityRegistryTest {
    @Test void installedDomainRequiresExactlyOneSuppliedOwnerAndUnknownParticipantCannotHide() {
        var mapper=mock(GovernanceMapper.class);when(mapper.responsibilityDomains()).thenReturn(List.of("server"));
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of())).isInstanceOf(ApiException.class);
        var owner=owner("server",List.of());
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner,owner))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner("project",List.of())))).isInstanceOf(ApiException.class);
        when(mapper.responsibilityDomains()).thenReturn(List.of());
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner))).isInstanceOf(ApiException.class);
    }
    @Test void ownerCannotPresentAnotherDomainOrInvalidOrDuplicateImpact() {
        var mapper=mock(GovernanceMapper.class);when(mapper.responsibilityDomains()).thenReturn(List.of("server"));UUID principal=UUID.randomUUID();
        var invalid=new PlatformResponsibilityParticipant.Impact("project",UUID.randomUUID(),"END_ROLE","1");
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner("server",List.of(invalid)))).preview(principal,PlatformAdministratorService.AccessAction.DEMOTE)).isInstanceOf(ApiException.class);
        var impact=new PlatformResponsibilityParticipant.Impact("server",UUID.randomUUID(),"END_ROLE","1");
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner("server",List.of(impact,impact)))).preview(principal,PlatformAdministratorService.AccessAction.DEMOTE)).isInstanceOf(ApiException.class);
        var contradictory=new PlatformResponsibilityParticipant.Impact("server",impact.resourceId(),"END_ROLE","2");
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner("server",List.of(impact,contradictory)))).preview(principal,PlatformAdministratorService.AccessAction.DEMOTE)).isInstanceOf(ApiException.class);
        var overflow=new PlatformResponsibilityParticipant.Impact("server",UUID.randomUUID(),"END_ROLE","9223372036854775808");
        assertThatThrownBy(()->new PlatformResponsibilityRegistry(mapper,List.of(owner("server",List.of(overflow)))).preview(principal,PlatformAdministratorService.AccessAction.DEMOTE)).isInstanceOf(ApiException.class);
    }
    @Test void registrationChangesAfterStartupInvalidateBothPreviewAndApply() {
        var mapper=mock(GovernanceMapper.class);when(mapper.responsibilityDomains()).thenReturn(List.of("server"));var registry=new PlatformResponsibilityRegistry(mapper,List.of(owner("server",List.of())));
        when(mapper.responsibilityDomains()).thenReturn(List.of("server","project"));
        assertThatThrownBy(()->registry.preview(UUID.randomUUID(),PlatformAdministratorService.AccessAction.SUSPEND)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->registry.apply(UUID.randomUUID(),PlatformAdministratorService.AccessAction.SUSPEND,List.of())).isInstanceOf(ApiException.class);
    }
    private static PlatformResponsibilityParticipant owner(String domain,List<PlatformResponsibilityParticipant.Impact> impacts){return new PlatformResponsibilityParticipant(){
        public String domain(){return domain;}
        public List<Impact> preview(UUID principal,PlatformAdministratorService.AccessAction action){return impacts;}
        public Set<UUID> apply(UUID principal,PlatformAdministratorService.AccessAction action,List<Impact> expected){return Set.of();}
    };}
}
