package com.aerodemo.roster.persistence.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Seeds demo data at startup when {@code roster.demo.seed-on-startup=true} (PRD 19). */
@Component
@ConditionalOnProperty(prefix = "roster.demo", name = "seed-on-startup", havingValue = "true")
class DemoDataStartupRunner implements ApplicationRunner {

  private final DemoDataSeeder seeder;

  DemoDataStartupRunner(DemoDataSeeder seeder) {
    this.seeder = seeder;
  }

  @Override
  public void run(ApplicationArguments args) {
    seeder.seedIfEmpty();
  }
}
