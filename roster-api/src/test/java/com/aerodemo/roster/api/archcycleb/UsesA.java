package com.aerodemo.roster.api.archcycleb;

import com.aerodemo.roster.api.archcyclea.UsesB;

/** Architecture fixture: other half of a deliberate package cycle. Not a Spring bean. */
public class UsesA {

  public UsesB other() {
    return null;
  }
}
