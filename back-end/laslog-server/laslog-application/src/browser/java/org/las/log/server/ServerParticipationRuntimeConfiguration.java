package org.las.log.server;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.visitor.*;
import org.las.log.server.infrastructure.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ServerRulesAcceptanceController.class)
public class ServerParticipationRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public ServerParticipationRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    ServerParticipationPolicy serverParticipationPolicy(
            ServerMapper servers,
            VisitorResourceRegistry registry,
            VisitorAssignmentService visitors) {
        return new ServerParticipationPolicy(servers, registry, visitors);
    }

    @Bean
    ServerParticipantAuthority serverParticipantAuthority(ServerParticipationPolicy policy) {
        return new ServerParticipantAuthority(policy);
    }

    @Bean
    ServerRulesAcceptanceService serverRulesAcceptance(
            ServerMapper servers,
            RuleAcceptanceMapper acceptances,
            ServerParticipationPolicy policy,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new ServerRulesAcceptanceService(
                servers,
                acceptances,
                policy,
                entry,
                facts,
                access,
                sessions,
                query.issuer(),
                time,
                transactions);
    }
}
