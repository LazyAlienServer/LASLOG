package org.las.log.gateway;

import java.time.Clock;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"laslog.gateway.enabled","laslog.onboarding.enabled"},havingValue="true")
@Import(GatewayManagementController.class)
public class GatewayRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;
    public GatewayRuntimeConfiguration(org.las.log.time.TimeAuthority time) { this.time=time; }
    @Bean GatewayEndpointManagement gatewayEndpointManagement(GatewayManagementService management,GatewayEndpointService inventory,org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints,GatewayMapper gateways,ServerMapper servers){return new GatewayEndpointManagement(management,inventory,endpoints,gateways,servers);}
    @Bean GatewayManagementService gatewayManagement(GatewayMapper mapper,EntryMapper entry,ServerMapper servers,GatewayCredentials credentials,
            SsoAccessObservationService access,SessionTokenCustody sessions,PasswordEvidenceCustody passwords,
            SsoAccessProperties policy,PlatformTransactionManager transactions) {
        return new GatewayManagementService(mapper,entry,servers,credentials,access,sessions,passwords,time,policy.issuer(),transactions);
    }
}
