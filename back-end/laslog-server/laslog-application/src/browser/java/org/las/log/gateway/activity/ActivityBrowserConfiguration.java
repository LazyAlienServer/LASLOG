package org.las.log.gateway.activity;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.CommunityDisplayNames;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.las.log.server.ServerAuthority;
import org.las.log.server.ServerParticipationPolicy;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {
            "laslog.onboarding.enabled",
            "laslog.activity.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.login.enabled",
            "laslog.gateway.admission.enabled",
            "laslog.gateway.binding.enabled"
        },
        havingValue = "true")
class ActivityBrowserConfiguration {
    @Bean
    ActivityBrowserService activityBrowserService(
            ActivitySettings settings,
            ActivityBrowserMapper mapper,
            TimeAuthority time,
            EntryMapper entry,
            AuthorizationSubjects facts,
            ServerParticipationPolicy participation,
            ServerAuthority authority,
            ServerMapper servers,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            ProtectedCursor cursor,
            SsoAccessProperties sso,
            ProfileMapper profiles) {
        var browser = new BrowserLoginAuthority(entry, sessions, access, sso.issuer());
        return new ActivityBrowserService(
                settings,
                mapper,
                time,
                entry,
                facts,
                participation,
                authority,
                servers,
                browser,
                cursor,
                sso.issuer(),
                new CommunityDisplayNames(profiles, sso.issuer()));
    }
}
