package com.aerodemo.roster.solver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Solver worker (PRD 17). It serves no API; its HTTP port only exposes actuator health. The queue
 * worker and CP-SAT model arrive in M5.
 */
@SpringBootApplication
public class RosterSolverApplication {

  public static void main(String[] args) {
    SpringApplication.run(RosterSolverApplication.class, args);
  }
}
