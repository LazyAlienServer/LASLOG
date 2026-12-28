package org.las.log.gateway;

import org.las.log.gateway.binding.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.EntrySubjects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.gateway.binding.enabled", "laslog.onboarding.enabled"},
        havingValue = "true")
public class MinecraftBrowserConfiguration {
    @Bean
    MinecraftBrowserConfirmation minecraftBrowserConfirmation(
            MinecraftBindingService bindings,
            MinecraftBindingMapper mapper,
            EntrySubjects.Command entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions) {
        return new MinecraftBrowserConfirmation(bindings, mapper, entry, access, sessions);
    }
}
