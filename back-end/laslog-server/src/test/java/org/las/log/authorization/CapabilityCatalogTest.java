package org.las.log.authorization;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;
import org.las.log.platform.visitor.VisitorCapability;

class CapabilityCatalogTest {
    @Test void definitionsAreReleaseControlledAndVisitorKeysExactlyMatchExistingSeven(){var definitions=CapabilityCatalog.definitions();assertThat(definitions).hasSize(47);
        assertThat(definitions.stream().map(CapabilityCatalog.Definition::key).distinct().count()).isEqualTo(47);
        assertThat(definitions.stream().filter(CapabilityCatalog.Definition::visitorGrantable).map(CapabilityCatalog.Definition::key)).containsExactlyInAnyOrder(java.util.Arrays.stream(VisitorCapability.values()).map(VisitorCapability::key).toArray(String[]::new));
        assertThatThrownBy(()->CapabilityCatalog.require("platform.*")).isInstanceOf(ApiException.class);assertThatThrownBy(()->CapabilityCatalog.require("retired.permission")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->CapabilityCatalog.require("minecraft.authentication_route.change")).isInstanceOf(ApiException.class);
    }
    @Test void definitionsCannotBecomeArbitraryRolesBaselineOrMembershipVisitorGrants(){for(var definition:CapabilityCatalog.definitions()){
        assertThat(definition.delegable()).isFalse();if(definition.source()==CapabilityCatalog.Source.BASELINE || definition.source()==CapabilityCatalog.Source.MEMBERSHIP || definition.source()==CapabilityCatalog.Source.SYSTEM_ROLE)assertThat(definition.visitorGrantable()).isFalse();}
        assertThatThrownBy(()->CapabilityCatalog.require("poll.vote").requiredCapabilities().add("platform.invitation.manage")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(CapabilityCatalog.require("poll.vote").requiredCapabilities()).containsExactly("poll.read");
    }
    @Test void identityRecoveryAndInactiveRoleFactsNeverGrantOrdinaryPlatformAuthority(){var definition=CapabilityCatalog.require("platform.administrator.manage");
        assertThat(PlatformAuthority.candidate(definition,false,false,false,true,true)).isFalse();assertThat(PlatformAuthority.candidate(definition,true,false,false,false,true)).isFalse();
        assertThat(PlatformAuthority.candidate(definition,true,false,true,true,true)).isFalse();assertThat(PlatformAuthority.candidate(definition,true,true,false,true,true)).isFalse();
        assertThat(PlatformAuthority.candidate(definition,true,false,false,true,false)).isFalse();assertThat(PlatformAuthority.candidate(definition,true,false,false,true,true)).isTrue();
    }
    @Test void plannedAndVisitorPathsCannotBeAllowedByPlatformCandidateFlags(){assertThat(PlatformAuthority.candidate(CapabilityCatalog.require("project.create"),true,false,false,true,true)).isFalse();
        assertThat(PlatformAuthority.candidate(CapabilityCatalog.require("server.access.qualify"),true,false,false,true,true)).isFalse();
        assertThat(PlatformAuthority.candidate(CapabilityCatalog.require("profile.self.read"),true,false,false,false,false)).isTrue();}
}
