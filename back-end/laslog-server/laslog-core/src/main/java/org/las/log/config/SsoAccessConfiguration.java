package org.las.log.config;

import java.net.http.HttpClient;
import org.las.log.identity.access.HttpSsoServiceAccessClient;
import org.las.log.identity.access.JdbcSsoAccessObservationRepository;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessProperties;
import org.las.log.identity.access.SsoServiceAccessClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SsoAccessProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso.access", name = "enabled", havingValue = "true")
public class SsoAccessConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public SsoAccessConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean(destroyMethod = "close")
    HttpClient ssoAccessHttpClient(SsoAccessProperties properties) {
        return HttpClient.newBuilder()
                .connectTimeout(properties.timeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Bean
    SsoServiceAccessClient ssoServiceAccessClient(
            HttpClient ssoAccessHttpClient, SsoAccessProperties properties) {
        return new HttpSsoServiceAccessClient(ssoAccessHttpClient, properties);
    }

    @Bean
    SsoAccessObservationService ssoAccessObservationService(
            SsoServiceAccessClient client,
            JdbcSsoAccessObservationRepository repository,
            SsoAccessProperties properties,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.identity.access.SsoQueryAdmission>
                    admission) {
        return new SsoAccessObservationService(
                client, repository, properties.issuer(), time, admission.getIfAvailable());
    }
}
