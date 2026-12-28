package org.las.log.config;

import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.login.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.platform.PlatformGate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayLoginProperties.class)
@ConditionalOnProperty(prefix = "laslog.gateway.login", name = "enabled", havingValue = "true")
public class GatewayLoginConfiguration {
    @Bean(initMethod = "start")
    org.las.log.time.GatewayTimeProofs gatewayTimeProofs(
            org.las.log.time.TimeAuthority time,
            org.las.log.time.TimeProofMapper mapper,
            PlatformTransactionManager transactions) {
        return new org.las.log.time.GatewayTimeProofs(time, mapper, transactions);
    }

    @Bean(destroyMethod = "close")
    OfficialNameProfiles officialNameProfiles(
            GatewayLoginProperties policy, org.las.log.time.TimeAuthority time) {
        return new OfficialNameProfiles(policy, time);
    }

    @Bean
    GatewayLoginService gatewayLoginService(
            GatewayLoginMapper mapper,
            GatewayServiceIdentity identities,
            OfficialNameProfiles profiles,
            GatewayLoginProperties policy,
            org.las.log.time.TimeAuthority time,
            org.las.log.time.GatewayTimeProofs proofs,
            org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.identity.access.SsoAccessObservationService>
                    access) {
        var service =
                new GatewayLoginService(
                        mapper, identities, profiles, policy, time, bindings, proofs);

        service.accountAccess(access.getIfAvailable());
        return service;
    }

    @Bean
    GatewayNativeTermination gatewayNativeTermination(
            GatewayLoginMapper mapper,
            GatewayServiceIdentity identities,
            org.las.log.time.TimeAuthority time,
            org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings,
            org.las.log.time.GatewayTimeProofs proofs) {
        return new GatewayNativeTermination(mapper, identities, time, bindings, proofs);
    }

    @Bean
    GatewayLoginCleanup gatewayLoginCleanup(
            GatewayLoginMapper mapper,
            org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper bindings,
            PlatformGate entry,
            org.las.log.time.TimeAuthority time,
            PlatformTransactionManager transactions) {
        return new GatewayLoginCleanup(mapper, bindings, entry, time, transactions);
    }

    @Bean
    GatewayLoginMaintenance gatewayLoginMaintenance(
            GatewayLoginCleanup cleanup, GatewayLoginProperties policy) {
        return new GatewayLoginMaintenance(cleanup, policy);
    }
}
