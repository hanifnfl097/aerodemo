package com.aerodemo.roster.api.common;

import com.aerodemo.roster.persistence.PersistenceConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** Wires the persistence module and the {@code roster.*} properties into the API. */
@Configuration(proxyBeanMethods = false)
@Import(PersistenceConfig.class)
@EnableConfigurationProperties(RosterProperties.class)
public class RosterApiConfig {}
