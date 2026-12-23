package org.las.log.config;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.AssignmentChanges;
import org.las.log.platform.governance.AuthorityRevision;
import org.las.log.server.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.server.infrastructure.WhitelistApplicationMapper;
import org.las.log.server.infrastructure.WhitelistReviewMapper;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Installed V21 storage always owns delivered responsibility cleanup, independent of HTTP/BFF
 * activation.
 */
@Configuration(proxyBeanMethods = false)
public class ServerOwnershipConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public ServerOwnershipConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    org.las.log.platform.retention.SharedRetentionService sharedRetention(
            org.las.log.platform.retention.infrastructure.RetentionMapper mapper,
            PlatformTransactionManager transactions) {
        return new org.las.log.platform.retention.SharedRetentionService(
                mapper, time, transactions);
    }

    @Bean
    WhitelistReminderService whitelistReminders(
            org.las.log.server.infrastructure.WhitelistReminderMapper mapper,
            WhitelistSupportService support,
            org.las.log.platform.notification.infrastructure.NotificationMapper notifications,
            EntryMapper entry,
            AuthorityRevision governance,
            PlatformTransactionManager transactions) {
        return new WhitelistReminderService(
                mapper,
                support,
                new org.las.log.platform.notification.WhitelistInbox(entry, notifications),
                governance,
                time,
                transactions);
    }

    @Bean
    WhitelistSupportService whitelistSupport(
            org.las.log.server.infrastructure.WhitelistSupportMapper mapper) {
        return new WhitelistSupportService(mapper, time);
    }

    @Bean
    ServerVisitorResourceOwner serverVisitorResourceOwner(
            ServerMapper servers,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            WhitelistEntitlementLifecycle lifecycle,
            WhitelistApplicationLifecycle applicationLifecycle) {
        return new ServerVisitorResourceOwner(
                servers, entitlements, applications, lifecycle, applicationLifecycle, time);
    }

    @Bean
    BanPolicy banPolicy(org.las.log.server.infrastructure.BanMapper mapper) {
        return new BanPolicy(mapper, time);
    }

    @Bean
    BanLifecycle banLifecycle(
            org.las.log.server.infrastructure.BanMapper mapper,
            ServerMapper servers,
            EntryMapper entry,
            AuthorizationSubjects facts,
            AuthorityRevision governance,
            PlatformTransactionManager transactions) {
        return new BanLifecycle(mapper, servers, entry, facts, governance, time, transactions);
    }

    @Bean
    ServerAssignmentLifecycle serverAssignmentLifecycle(
            ServerMapper mapper,
            EntryMapper entry,
            AssignmentChanges governance,
            AuthorizationSubjects facts,
            PlatformTransactionManager transactions) {
        return new ServerAssignmentLifecycle(mapper, entry, governance, facts, time, transactions);
    }

    @Bean
    ServerResponsibilityParticipant serverResponsibilities(
            ServerMapper mapper, ServerAssignmentLifecycle lifecycle) {
        return new ServerResponsibilityParticipant(mapper, lifecycle, time);
    }

    @Bean
    WhitelistApplicationLifecycle whitelistApplicationLifecycle(
            WhitelistApplicationMapper mapper,
            ServerMapper servers,
            EntryMapper entry,
            AuthorityRevision governance,
            AuthorizationSubjects facts) {
        return new WhitelistApplicationLifecycle(mapper, servers, entry, governance, facts, time);
    }

    @Bean
    WhitelistApplicationResponsibilities whitelistApplicationResponsibilities(
            WhitelistApplicationMapper mapper,
            ServerMapper servers,
            WhitelistApplicationLifecycle lifecycle) {
        return new WhitelistApplicationResponsibilities(mapper, servers, lifecycle);
    }

    @Bean
    WhitelistEntitlementLifecycle whitelistEntitlementLifecycle(
            WhitelistReviewMapper mapper,
            ServerMapper servers,
            EntryMapper entry,
            AuthorityRevision governance,
            AuthorizationSubjects facts,
            PlatformTransactionManager transactions,
            WhitelistApplicationLifecycle applications,
            org.las.log.server.infrastructure.EntitlementGovernanceMapper extensions) {
        return new WhitelistEntitlementLifecycle(
                mapper,
                servers,
                entry,
                governance,
                facts,
                time,
                transactions,
                applications,
                extensions);
    }

    @Bean
    WhitelistEntitlementResponsibilities whitelistEntitlementResponsibilities(
            WhitelistReviewMapper mapper,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle) {
        return new WhitelistEntitlementResponsibilities(mapper, servers, lifecycle, time);
    }
}
