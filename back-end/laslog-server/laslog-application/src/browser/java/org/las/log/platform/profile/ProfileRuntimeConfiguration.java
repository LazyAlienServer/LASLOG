package org.las.log.platform.profile;

import org.las.log.api.pagination.ProtectedCursor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AvatarBudgetProperties.class)
@Import({ProfileController.class, ScopedAvatarController.class})
public class ProfileRuntimeConfiguration {
    @Bean
    ScopedAvatarQuery scopedAvatarQuery(
            AvatarBudget budget,
            org.las.log.platform.profile.infrastructure.ProfileMapper profiles,
            org.las.log.work.WorkAttributionQueries works,
            org.las.log.poll.PollBallotQueries polls) {
        return new ScopedAvatarQuery(
                budget,
                profiles,
                works::avatar,
                (caller, resource, target, lease, thumbnail) ->
                        polls.avatar(caller, resource, target, caller.issuer(), lease, thumbnail));
    }

    private final org.las.log.time.TimeAuthority time;

    public ProfileRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    @org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization
    AvatarBudget avatarBudget(AvatarBudgetProperties properties, javax.sql.DataSource dataSource)
            throws java.sql.SQLException {
        var pool = dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class);
        return properties.create(pool.getMaximumPoolSize());
    }

    @Bean
    AvatarResponse avatarResponse(AvatarBudget avatarBudget) {
        return new AvatarResponse(avatarBudget);
    }

    @Bean
    org.springframework.boot.web.server.WebServerFactoryCustomizer<
                    org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory>
            avatarTransport() {
        return factory -> factory.addContextValves(new AvatarTransportValve());
    }

    @Bean
    AvatarBackfillScheduler avatarBackfill(
            AvatarBudget budget,
            org.las.log.platform.profile.infrastructure.ProfileMapper profiles,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.springframework.jdbc.core.simple.JdbcClient jdbc,
            org.springframework.transaction.PlatformTransactionManager transactions,
            AvatarBudgetProperties properties) {
        var task =
                new AvatarBackfill(
                        budget, profiles, entry, jdbc, transactions, properties.reverify());
        return new AvatarBackfillScheduler(task, budget);
    }

    @Bean
    ProfileAccess profileCallerAccess(
            org.las.log.platform.profile.infrastructure.ProfileMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.bff.BffProperties bff) {
        return new ProfileAccess(
                mapper, entry, access, sessions, passwords, bff.issuer().toString());
    }

    @Bean
    ProfileDirectory profileDirectory(
            ProfileAccess access,
            org.las.log.platform.profile.infrastructure.ProfileMapper mapper,
            ProfileActivity activity,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            AvatarBudget avatarBudget,
            ProtectedCursor cursors,
            org.las.log.identity.bff.BffProperties bff) {
        return new ProfileDirectory(
                access,
                mapper,
                activity,
                entry,
                avatarBudget,
                cursors,
                time,
                bff.issuer().toString());
    }

    @Bean
    PlatformProfileService platformProfileService(
            org.las.log.platform.profile.infrastructure.ProfileMapper mapper,
            ProfileActivity activity,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            ProfileAccess access,
            org.las.log.identity.bff.BffProperties bff,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.springframework.transaction.PlatformTransactionManager transactions,
            org.springframework.context.ApplicationEventPublisher events,
            AvatarBudget avatarBudget) {
        return new PlatformProfileService(
                mapper,
                activity,
                entry,
                access,
                passwords,
                time,
                bff.issuer().toString(),
                transactions,
                events,
                avatarBudget);
    }
}
