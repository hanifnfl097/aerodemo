package com.aerodemo.roster.persistence.archfixtures;

import com.aerodemo.roster.api.archfixtures.FakeApiService;

/** Fixture: a persistence class that wrongly depends on the api module. */
public class RepositoryThatUsesApi {

  public String load(FakeApiService service) {
    return service.name();
  }
}
