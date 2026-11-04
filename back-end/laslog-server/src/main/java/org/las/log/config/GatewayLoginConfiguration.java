package org.las.log.config;

import java.time.Clock;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.login.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(GatewayLoginProperties.class)
@ConditionalOnProperty(prefix="laslog.gateway.login",name="enabled",havingValue="true")
public class GatewayLoginConfiguration {
    @Bean(destroyMethod="close") OfficialNameProfiles officialNameProfiles(GatewayLoginProperties policy,@org.springframework.beans.factory.annotation.Qualifier("gatewayLoginClock") org.springframework.beans.factory.ObjectProvider<Clock> clock) {return new OfficialNameProfiles(policy,clock.getIfAvailable(()->new GatewayLoginClock(Clock.systemUTC(),System::nanoTime)));}
    @Bean GatewayLoginService gatewayLoginService(GatewayLoginMapper mapper,GatewayServiceIdentity identities,OfficialNameProfiles profiles,
            GatewayLoginProperties policy,EntryMapper entry,PlatformTransactionManager transactions,@org.springframework.beans.factory.annotation.Qualifier("gatewayLoginClock") org.springframework.beans.factory.ObjectProvider<Clock> clock,org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings,org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> access) {
        var service=new GatewayLoginService(mapper,identities,profiles,policy,clock.getIfAvailable(()->new GatewayLoginClock(Clock.systemUTC(),System::nanoTime)),entry,transactions,bindings);service.accountAccess(access.getIfAvailable());return service;
    }
    @Bean GatewayLoginMaintenance gatewayLoginMaintenance(GatewayLoginService service,GatewayLoginProperties policy) {return new GatewayLoginMaintenance(service,policy);}
}
