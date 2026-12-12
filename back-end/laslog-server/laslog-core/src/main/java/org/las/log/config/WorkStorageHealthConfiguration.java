package org.las.log.config;

import org.las.log.work.ContentFileStore;
import org.las.log.work.WorkStorageHealthIndicator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Health membership is shared with the non-Web host; disabled storage never installs file ownership/runtime. */
@Configuration(proxyBeanMethods=false)
public class WorkStorageHealthConfiguration {
    @Bean WorkStorageHealthIndicator workStorageHealthIndicator(Environment environment,ObjectProvider<ContentFileStore> store){
        return new WorkStorageHealthIndicator(environment.getProperty("laslog.onboarding.enabled",Boolean.class,false),store::getIfAvailable);
    }
}
