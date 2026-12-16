package org.las.log.config;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.las.log.work.WorkProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.*;

/**
 * Bounded rejection drain, not domain upload permission. Oversized hostile requests still
 * terminate.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public class ContentUploadTransportConfiguration {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> contentUploadRejectionBudget(
            WorkProperties properties) {
        int bytes = Math.toIntExact(Math.max(properties.files().maxTotalBytes(), 20_000_000L));
        return factory ->
                factory.addConnectorCustomizers(
                        connector -> {
                            if (!(connector.getProtocolHandler()
                                    instanceof AbstractHttp11Protocol<?> protocol))
                                throw new IllegalStateException(
                                        "Content upload rejection requires bounded Tomcat HTTP transport");
                            protocol.setMaxSwallowSize(bytes);
                        });
    }
}
