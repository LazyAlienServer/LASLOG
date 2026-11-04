package org.las.log.config;

import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.execution.*;
import org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.gateway.execution",name="enabled",havingValue="true")
@EnableConfigurationProperties(GatewayExecutionProperties.class)
public class GatewayExecutionConfiguration {
    @Bean(destroyMethod="close") GatewayExecutionService gatewayExecutionService(GatewayExecutionMapper mapper,GatewayServiceIdentity identities,GatewayExecutionProperties properties){return new GatewayExecutionService(mapper,identities,properties);}
}
