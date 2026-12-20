package com.aerodemo.roster.rules;

import java.util.Arrays;
import java.util.List;

/** Seat a crew member fills on the aircraft (PRD 6, 7). Each position belongs to one group. */
public enum Position {
  CAPTAIN(RoleGroup.COCKPIT),
  FIRST_OFFICER(RoleGroup.COCKPIT),
  PURSER(RoleGroup.CABIN),
  FLIGHT_ATTENDANT(RoleGroup.CABIN);

  private final RoleGroup roleGroup;

  Position(RoleGroup roleGroup) {
    this.roleGroup = roleGroup;
  }

  public RoleGroup roleGroup() {
    return roleGroup;
  }

  /** Positions of one group, in declaration order. */
  public static List<Position> ofGroup(RoleGroup group) {
    return Arrays.stream(values()).filter(p -> p.roleGroup == group).toList();
  }
}
