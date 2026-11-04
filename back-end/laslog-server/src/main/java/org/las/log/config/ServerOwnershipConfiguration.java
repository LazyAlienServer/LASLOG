package org.las.log.config;

import java.time.Clock;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.server.infrastructure.WhitelistApplicationMapper;
import org.las.log.server.infrastructure.WhitelistReviewMapper;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

/** Installed V21 storage always owns delivered responsibility cleanup, independent of HTTP/BFF activation. */
@Configuration(proxyBeanMethods=false)
public class ServerOwnershipConfiguration {
    @Bean org.las.log.platform.retention.SharedRetentionService sharedRetention(org.las.log.platform.retention.infrastructure.RetentionMapper mapper,PlatformTransactionManager transactions){return new org.las.log.platform.retention.SharedRetentionService(mapper,Clock.systemUTC(),transactions);}
    @Bean WhitelistReminderService whitelistReminders(org.las.log.server.infrastructure.WhitelistReminderMapper mapper,WhitelistSupportService support,org.las.log.platform.notification.infrastructure.NotificationMapper notifications,EntryMapper entry,GovernanceMapper governance,PlatformTransactionManager transactions){return new WhitelistReminderService(mapper,support,notifications,entry,governance,Clock.systemUTC(),transactions);}
    @Bean WhitelistSupportService whitelistSupport(org.las.log.server.infrastructure.WhitelistSupportMapper mapper){return new WhitelistSupportService(mapper,Clock.systemUTC());}
    @Bean ServerVisitorResourceOwner serverVisitorResourceOwner(ServerMapper servers,WhitelistReviewMapper entitlements,WhitelistApplicationMapper applications,WhitelistEntitlementLifecycle lifecycle,WhitelistApplicationLifecycle applicationLifecycle){return new ServerVisitorResourceOwner(servers,entitlements,applications,lifecycle,applicationLifecycle,Clock.systemUTC());}
    @Bean BanPolicy banPolicy(org.las.log.server.infrastructure.BanMapper mapper){return new BanPolicy(mapper,Clock.systemUTC());}
    @Bean BanLifecycle banLifecycle(org.las.log.server.infrastructure.BanMapper mapper,ServerMapper servers,EntryMapper entry,AuthorizationFactsMapper facts,GovernanceMapper governance,PlatformTransactionManager transactions){return new BanLifecycle(mapper,servers,entry,facts,governance,Clock.systemUTC(),transactions);}
    @Bean ServerAssignmentLifecycle serverAssignmentLifecycle(ServerMapper mapper,EntryMapper entry,GovernanceMapper governance,AuthorizationFactsMapper facts,PlatformTransactionManager transactions){return new ServerAssignmentLifecycle(mapper,entry,governance,facts,Clock.systemUTC(),transactions);}
    @Bean ServerResponsibilityParticipant serverResponsibilities(ServerMapper mapper,ServerAssignmentLifecycle lifecycle){return new ServerResponsibilityParticipant(mapper,lifecycle,Clock.systemUTC());}
    @Bean WhitelistApplicationLifecycle whitelistApplicationLifecycle(WhitelistApplicationMapper mapper,ServerMapper servers,EntryMapper entry,GovernanceMapper governance,AuthorizationFactsMapper facts){return new WhitelistApplicationLifecycle(mapper,servers,entry,governance,facts,Clock.systemUTC());}
    @Bean WhitelistApplicationResponsibilities whitelistApplicationResponsibilities(WhitelistApplicationMapper mapper,ServerMapper servers,WhitelistApplicationLifecycle lifecycle){return new WhitelistApplicationResponsibilities(mapper,servers,lifecycle);}
    @Bean WhitelistEntitlementLifecycle whitelistEntitlementLifecycle(WhitelistReviewMapper mapper,ServerMapper servers,EntryMapper entry,GovernanceMapper governance,AuthorizationFactsMapper facts,PlatformTransactionManager transactions,WhitelistApplicationLifecycle applications,org.las.log.server.infrastructure.EntitlementGovernanceMapper extensions){return new WhitelistEntitlementLifecycle(mapper,servers,entry,governance,facts,Clock.systemUTC(),transactions,applications,extensions);}
    @Bean WhitelistEntitlementResponsibilities whitelistEntitlementResponsibilities(WhitelistReviewMapper mapper,ServerMapper servers,WhitelistEntitlementLifecycle lifecycle){return new WhitelistEntitlementResponsibilities(mapper,servers,lifecycle,Clock.systemUTC());}
}
