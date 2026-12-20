package com.aerodemo.roster.api.archcyclea;

import com.aerodemo.roster.api.archcycleb.UsesA;

/** Architecture fixture: half of a deliberate package cycle. Not a Spring bean. */
public class UsesB {

  public UsesA other() {
    return null;
  }
}
