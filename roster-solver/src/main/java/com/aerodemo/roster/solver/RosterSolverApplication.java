package com.aerodemo.roster.solver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Solver worker (PRD 17): takes queued solver runs, builds the CP-SAT model and stores suggestions.
 * It serves no API; its HTTP port only exposes actuator health.
 */
@SpringBootApplication
public class RosterSolverApplication {

  public static void main(String[] args) {
    SpringApplication.run(RosterSolverApplication.class, args);
  }
}
