package com.aerodemo.roster.solver.testsupport;

import com.aerodemo.roster.testsupport.PostgresTestcontainersConfig;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * The whole worker against real PostgreSQL, with polling switched off so tests drive it. The demo
 * seeder is available but does not run on startup.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(OrToolsAvailable.class)
@SpringBootTest(
    properties = {
      "roster.demo.enabled=true",
      "roster.demo.seed-on-startup=false",
      "roster.demo.password=demo-password-for-tests"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresTestcontainersConfig.class, SolverTestBeans.class})
public @interface SolverIntegrationTest {}
