package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.persistence.demo.PasswordHasher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Lets the demo seeder in roster-persistence hash passwords with the API's bcrypt encoder. */
@Component
class BcryptPasswordHasher implements PasswordHasher {

  private final PasswordEncoder encoder;

  BcryptPasswordHasher(PasswordEncoder encoder) {
    this.encoder = encoder;
  }

  @Override
  public String hash(String rawPassword) {
    return encoder.encode(rawPassword);
  }
}
