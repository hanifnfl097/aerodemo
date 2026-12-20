package com.aerodemo.roster.testsupport.persistence;

import com.aerodemo.roster.persistence.PersistenceConfig;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** Minimal Spring Boot application for the persistence module's own integration tests. */
@SpringBootApplication
@Import(PersistenceConfig.class)
public class PersistenceTestApplication {}
