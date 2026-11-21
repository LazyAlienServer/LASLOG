package org.las.log.platform.recovery.host;

import org.las.log.platform.recovery.PlatformRecoveryService;
import org.las.log.platform.recovery.HostSecurity;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Separate non-web host process: never imports LasLogApplication, session custody startup or BFF. */
@SpringBootConfiguration
@EnableAutoConfiguration(excludeName={"org.las.sso.client.LasSsoClientAutoConfiguration","org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"})
@EnableConfigurationProperties({org.las.log.identity.access.SsoAccessProperties.class,org.las.log.identity.session.SecurityStateProperties.class})
@Import({org.las.log.config.MyBatisPersistenceConfiguration.class,org.las.log.config.SsoAccessConfiguration.class,
        org.las.log.identity.access.JdbcSsoAccessObservationRepository.class,org.las.log.config.TimeAuthorityConfiguration.class,org.las.log.config.WorkStorageHealthConfiguration.class})
public class PlatformHostApplication {
    public static void main(String[] args) {
        var nativeHost=HostSecurity.current(); // runtime OS selection and authorization before datasource/config access
        var application=new SpringApplication(PlatformHostApplication.class);application.setWebApplicationType(WebApplicationType.NONE);
        application.setRegisterShutdownHook(false);
        boolean succeeded=true;
        try(var context=application.run(new String[0])) {
            var service=context.getBean(PlatformRecoveryService.class);
            var console=System.console();if(console==null)throw new IllegalStateException("Interactive identified host console required");
            if(args.length==2 && args[0].equals("issue")) {
                var issued=service.issue(args[1],nativeHost.operator());
                console.printf("Claim reference: %s%nMode: %s%n%sOne-delivery claim: %s%n",issued.claimId(),issued.mode(),
                        HostClaimConfirmation.deadline(issued.expiresAt(),java.time.Clock.systemDefaultZone()),issued.token());
                console.printf("十分钟内完成浏览器绑定、主机确认和浏览器激活；绑定或确认不延长期限。%n");
            } else if(args.length==2 && args[0].equals("confirm")) {
                succeeded=HostClaimConfirmation.run(service,nativeHost,java.util.UUID.fromString(args[1]),java.time.Clock.systemDefaultZone(),
                        text->console.printf("%s",text),prompt->console.readLine("%s",prompt));
            } else if(args.length==2 && args[0].equals("confirm-operation")) {
                var operation=service.hostOperation(java.util.UUID.fromString(args[1]));var view=service.inspectHost(operation.claimId());
                console.printf("Issuer: %s%nSubject: %s%nAction: %s%nTarget: %s%nReason: %s%n",view.issuer(),view.subject(),operation.action(),operation.target(),operation.reason());
                if(!operation.id().toString().equals(console.readLine("Type operation UUID to confirm: ")))throw new IllegalStateException("Operation confirmation rejected");
                service.confirmOperation(operation.id(),nativeHost.operator(),nativeHost);console.printf("Operation OS evidence committed; browser must explicitly apply.%n");
            } else if(args.length==2 && args[0].equals("close")) {
                var id=java.util.UUID.fromString(args[1]);if(!id.toString().equals(console.readLine("Type claim UUID to close without granting authority: ")))throw new IllegalStateException("Close rejected");
                service.closeHost(id,nativeHost.operator(),nativeHost);console.printf("Claim closed.%n");
            } else throw new IllegalArgumentException("Commands: issue BOOTSTRAP|RECOVERY, confirm <claimId>, confirm-operation <operationId>, close <claimId>");
        }
        if(!succeeded)System.exit(1);
    }
    @Bean PlatformRecoveryService hostRecovery(org.las.log.platform.recovery.infrastructure.RecoveryMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SecurityStateProperties keys,org.las.log.identity.access.SsoAccessProperties policy,
            org.springframework.transaction.PlatformTransactionManager transactions,org.springframework.core.env.Environment environment,
            org.springframework.jdbc.core.simple.JdbcClient jdbc,org.las.log.time.TimeAuthority time) {
        if(!policy.enabled() || !environment.getProperty("laslog.host-tool.enabled",Boolean.class,false))throw new IllegalStateException("Explicit host-tool/query configuration required");
        if(jdbc.sql("SELECT count(*) FROM public.flyway_schema_history WHERE version='11' AND success").query(Long.class).single()!=1)throw new IllegalStateException("Host tool requires an already migrated V11 database");
        return new PlatformRecoveryService(mapper,entry,access,null,null,keys,time,policy.issuer(),transactions);
    }
}
