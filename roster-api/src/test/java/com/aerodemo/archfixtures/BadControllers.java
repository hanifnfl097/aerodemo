package com.aerodemo.archfixtures;

import com.aerodemo.roster.persistence.reference.Airport;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Deliberate architecture violations, outside the scanned package so Spring never registers them.
 * Each one proves that a rule in ArchitectureRules actually fails.
 */
public final class BadControllers {

  private BadControllers() {}

  @RestController
  public static class ReturnsEntityInGeneric {
    @GetMapping("/fixture/airports")
    @PreAuthorize("permitAll()")
    public ResponseEntity<List<Airport>> airports() {
      return ResponseEntity.ok(List.of());
    }
  }

  @RestController
  public static class ReturnsEntity {
    @GetMapping("/fixture/airport")
    @PreAuthorize("permitAll()")
    public Airport airport() {
      return null;
    }
  }

  @RestController
  public static class WithoutPreAuthorize {
    @GetMapping("/fixture/open")
    public String open() {
      return "";
    }
  }

  @RestController
  public static class WellBehaved {
    @GetMapping("/fixture/fine")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<String>> fine() {
      return ResponseEntity.ok(List.of());
    }
  }

  public static class FieldInjected {
    @Autowired Clock clock;
  }
}
