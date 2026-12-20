package com.aerodemo.roster.persistence.demo;

/**
 * Hashes demo account passwords. Implemented by the API with bcrypt, so this module does not depend
 * on Spring Security.
 */
@FunctionalInterface
public interface PasswordHasher {

  String hash(String rawPassword);
}
