package org.las.log.config;

import org.las.log.gateway.*;
import org.las.log.gateway.admission.*;
import org.las.log.gateway.admission.infrastructure.GatewayAdmissionMapper;
import org.las.log.gateway.binding.MinecraftBindingService;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerRestrictions;
import org.las.log.server.ServerScopes;
import org.las.log.server.WhitelistSupport;
import org.las.log.server.infrastructure.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.gateway.admission", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(GatewayAdmissionProperties.class)
public class GatewayAdmissionConfiguration {
    @Bean
    GatewayAdmissionService gatewayAdmissionService(
            GatewayAdmissionMapper mapper,
            GatewayServiceIdentity identities,
            GatewayMapper gateways,
            GatewayLoginMapper login,
            GatewayLoginService lifecycle,
            MinecraftBindingService binding,
            MinecraftBindingMapper links,
            EntryMapper entry,
            ServerScopes servers,
            WhitelistSupport support,
            ServerRestrictions bans,
            SsoAccessObservationService access,
            GatewayAdmissionProperties policy,
            org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper execution,
            org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints) {
        return new GatewayAdmissionService(
                mapper,
                identities,
                gateways,
                login,
                lifecycle,
                binding,
                links,
                entry,
                servers,
                support,
                bans,
                access,
                policy,
                execution,
                endpoints);
    }
}
