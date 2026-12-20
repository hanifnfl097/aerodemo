package com.aerodemo.roster.persistence;

import com.aerodemo.roster.persistence.demo.DemoDataProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Entry point of the persistence module. Applications import this class to get entities,
 * repositories and persistence-side components such as the demo data seeder.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = PersistenceConfig.class)
@EnableJpaRepositories(basePackageClasses = PersistenceConfig.class)
@ComponentScan(basePackageClasses = PersistenceConfig.class)
@EnableConfigurationProperties(DemoDataProperties.class)
public class PersistenceConfig {}
