package org.las.log.probe;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.session.LocalCacheScope;
import org.jooq.DSLContext;
import org.mybatis.spring.boot.autoconfigure.ConfigurationCustomizer;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** Isolated auto-configuration check, no production component scanning or server. */
@SpringBootConfiguration
@EnableAutoConfiguration
public class ProbeApplication {
    @Bean static BeanPostProcessor countQueries() {
        return new BeanPostProcessor() {
            @Override public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource source ? new CountingDataSource(source) : bean;
            }
        };
    }
    @Bean JooqCandidate jooqCandidate(DSLContext sql) {
        sql.settings().setExecuteLogging(false);
        return new JooqCandidate(sql);
    }
    @Bean MyBatisCandidate myBatisCandidate(ProbeMapper mapper) { return new MyBatisCandidate(mapper); }
    @Bean ConfigurationCustomizer myBatisConfiguration() {
        return configuration -> {
            configuration.setCacheEnabled(false);
            configuration.setLocalCacheScope(LocalCacheScope.STATEMENT);
            configuration.getTypeHandlerRegistry().register(UUID.class, UuidHandler.class);
            configuration.getTypeHandlerRegistry().register(Instant.class, InstantHandler.class);
        };
    }
}
