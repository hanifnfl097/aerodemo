package com.aerodemo.roster.testsupport.persistence;

import com.aerodemo.roster.testsupport.PostgresTestcontainersConfig;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Spring Boot test against real PostgreSQL for the persistence module. Properties are inline, not
 * in an application-test.yml, so they never shadow the API's file of the same name.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
    classes = PersistenceTestApplication.class,
    properties = {
      "spring.jpa.open-in-view=false",
      "spring.jpa.hibernate.ddl-auto=validate",
      "spring.flyway.locations=classpath:db/migration",
      "roster.demo.enabled=true",
      "roster.demo.seed-on-startup=false",
      "roster.demo.password=demo-password-for-tests"
    })
@Import({PostgresTestcontainersConfig.class, PersistenceTestBeans.class})
public @interface PersistenceIntegrationTest {}
