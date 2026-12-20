package com.aerodemo.roster.api.common.error;

/** Finds which database constraint rejected a write (PRD 15.1 item 4). */
public final class Constraints {

  private Constraints() {}

  /** True when {@code name} appears in the message of the error or one of its causes. */
  public static boolean violated(Throwable error, String name) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      String message = cause.getMessage();
      if (message != null && message.contains(name)) {
        return true;
      }
    }
    return false;
  }
}
