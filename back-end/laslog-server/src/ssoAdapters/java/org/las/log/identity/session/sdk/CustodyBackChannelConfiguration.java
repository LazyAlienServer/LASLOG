package org.las.log.identity.session.sdk;

import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CustodyBackChannelProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso-backchannel", name = "enabled", havingValue = "true")
public class CustodyBackChannelConfiguration {
    @Bean
    LogoutReplayCustody logoutReplayCustody(
            LogoutReplayMapper mapper, CustodyBackChannelProperties policy, TimeAuthority time) {
        return new LogoutReplayCustody(mapper, time, policy.replayRetention());
    }
}
