package org.las.log.distribution;

import java.nio.file.*;
import java.time.*;
import org.las.log.LasLogApplication;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;

/** Test-only process launcher; neither this class nor its offset input is included in runtime artifacts. */
public final class ClockSmokeApplication {
    public static void main(String[] args){var application=new SpringApplication(LasLogApplication.class,Fixture.class);application.setAllowBeanDefinitionOverriding(true);application.run(args);}
    @TestConfiguration(proxyBeanMethods=false)
    static class Fixture {
        @Bean(name="timeAuthority") TimeAuthority smokeTime(){
            Path input=Path.of(System.getProperty("laslog.fixture.offset"));
            Clock wall=new Clock(){
                public Instant instant(){try{return Instant.now().plusMillis(Long.parseLong(Files.readString(input).trim()));}catch(Exception failure){throw new IllegalStateException("Clock fixture unavailable");}}
                public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}
            };
            return new TimeAuthority(wall,System::nanoTime);
        }
        @Bean org.springframework.beans.factory.SmartInitializingSingleton oneAuthority(org.springframework.context.ApplicationContext context){return ()->{if(context.getBeansOfType(TimeAuthority.class).size()!=1)throw new IllegalStateException("Clock fixture must replace, not add, production authority");};}
    }
}
