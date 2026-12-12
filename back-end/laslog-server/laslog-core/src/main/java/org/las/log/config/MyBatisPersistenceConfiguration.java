package org.las.log.config;

import java.time.Instant;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.las.log.persistence.mybatis.UtcInstantTypeHandler;
import org.las.log.persistence.mybatis.UuidTypeHandler;
import org.mybatis.spring.annotation.MapperScan;
import org.mybatis.spring.boot.autoconfigure.ConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackages = "org.las.log", annotationClass = Mapper.class)
public class MyBatisPersistenceConfiguration {

    @Bean
    ConfigurationCustomizer postgresMyBatisTypes() {
        return configuration -> {
            configuration.getTypeHandlerRegistry().register(UUID.class, UuidTypeHandler.class);
            configuration.getTypeHandlerRegistry().register(Instant.class, UtcInstantTypeHandler.class);
        };
    }
}
