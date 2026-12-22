package com.aerodemo.roster.persistence.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Demo data settings (PRD 19, 21.3).
 *
 * @param enabled creates the seeder bean; only the API sets it, in the local, demo and test
 *     profiles
 * @param seedOnStartup seeds at startup when the database holds no crew
 * @param password password of every demo account, from {@code ROSTER_DEMO_PASSWORD}
 * @param resetEnabled opens {@code POST /admin/demo-data/reset} (PRD 13.12); the demo profile only,
 *     plus tests
 */
@ConfigurationProperties(prefix = "roster.demo")
public record DemoDataProperties(
    boolean enabled, boolean seedOnStartup, String password, boolean resetEnabled) {}
