package org.las.log.gateway;

import org.las.log.gateway.binding.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"laslog.gateway.binding.enabled","laslog.onboarding.enabled"},havingValue="true")
public class MinecraftBrowserConfiguration {
    @Bean MinecraftBrowserConfirmation minecraftBrowserConfirmation(MinecraftBindingService bindings,MinecraftBindingMapper mapper,GatewayLoginService lifecycle,EntryMapper entry,SsoAccessObservationService access,SessionTokenCustody sessions,
            org.las.log.identity.bff.BffProperties bff,MinecraftBindingProperties policy){
        if(!bff.publicOrigin().equals(policy.confirmationOrigin()))throw new IllegalStateException("Minecraft confirmation must use the current BFF origin");
        return new MinecraftBrowserConfirmation(bindings,mapper,lifecycle,entry,access,sessions);
    }
}
