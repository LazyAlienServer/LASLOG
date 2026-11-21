package org.las.log.platform.recovery;

import java.time.Clock;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(RecoveryController.class)
public class RecoveryRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;
    public RecoveryRuntimeConfiguration(org.las.log.time.TimeAuthority time) { this.time=time; }
    @Bean PlatformRecoveryService platformRecoveryService(RecoveryMapper mapper,EntryMapper entry,SsoAccessObservationService access,
            SessionTokenCustody sessions,PasswordEvidenceCustody passwords,SecurityStateProperties keys,
            org.las.log.identity.bff.BffProperties bff,PlatformTransactionManager transactions) {
        return new PlatformRecoveryService(mapper,entry,access,sessions,passwords,keys,time,bff.issuer().toString(),transactions);
    }
}
