package com.aerodemo.roster.solver.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the polling and recovery loops. Tests switch it off with {@code
 * roster.solver.scheduling-enabled=false} and drive the worker directly.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "roster.solver.scheduling-enabled", matchIfMissing = true)
public class SchedulingConfig {}
