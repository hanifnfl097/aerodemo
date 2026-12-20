package com.aerodemo.roster.rules.archfixtures;

import com.aerodemo.roster.api.archfixtures.FakeApiService;

/** Fixture: a rules class that wrongly reaches into the api module. */
public class RuleThatUsesApi {

  public String describe(FakeApiService service) {
    return service.name();
  }
}
