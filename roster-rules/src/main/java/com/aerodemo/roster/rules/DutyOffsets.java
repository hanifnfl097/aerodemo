package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.Objects;

/**
 * Report and release offsets of PRD 10 ({@code roster.duty.*}): report is the first departure minus
 * the group's offset, release the last arrival plus {@code release}.
 */
public record DutyOffsets(Duration reportCockpit, Duration reportCabin, Duration release) {

  public DutyOffsets {
    Objects.requireNonNull(reportCockpit, "reportCockpit");
    Objects.requireNonNull(reportCabin, "reportCabin");
    Objects.requireNonNull(release, "release");
  }

  public Duration reportOffset(RoleGroup group) {
    return switch (group) {
      case COCKPIT -> reportCockpit;
      case CABIN -> reportCabin;
    };
  }
}
