package com.aerodemo.roster.persistence.rules;

import com.aerodemo.roster.rules.DutyOffsets;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Report and release offsets of PRD 10 ({@code roster.duty.*}). */
@Validated
@ConfigurationProperties(prefix = "roster.duty")
public record DutyProperties(
    @NotNull Duration reportOffsetCockpit,
    @NotNull Duration reportOffsetCabin,
    @NotNull Duration releaseOffset) {

  public DutyOffsets offsets() {
    return new DutyOffsets(reportOffsetCockpit, reportOffsetCabin, releaseOffset);
  }
}
