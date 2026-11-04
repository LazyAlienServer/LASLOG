package org.las.log.config;

import org.las.log.gateway.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.binding.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.login.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(MinecraftBindingProperties.class)
@ConditionalOnProperty(prefix="laslog.gateway.binding",name="enabled",havingValue="true")
public class MinecraftBindingConfiguration {
    @Bean MinecraftBindingService minecraftBindingService(MinecraftBindingMapper mapper,GatewayLoginMapper login,GatewayMapper gateways,GatewayServiceIdentity identities,
            GatewayLoginService lifecycle,MinecraftBindingProperties policy){
        return new MinecraftBindingService(mapper,login,gateways,identities,lifecycle,policy);
    }
}
