package com.aerodemo.roster.solver.worker;

import com.google.ortools.Loader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Loads the OR-Tools native libraries once (PRD 17.1).
 *
 * <p>On Windows, JDK builds ship their own {@code msvcp140.dll}, and the JVM loads it at startup.
 * OR-Tools 9.15 needs the Visual C++ runtime 14.40 or newer; with an older copy its native code
 * crashes the whole JVM inside {@code std::mutex}. Before loading, this class reads the version of
 * the JDK's copy and refuses with a clear message instead (ADR 0002). The worker image runs on
 * Linux, where none of this applies.
 */
public final class OrToolsNative {

  /** First Visual C++ runtime OR-Tools 9.15 works with: 14.40 (Visual Studio 2022 17.10). */
  static final int MIN_MAJOR = 14;

  static final int MIN_MINOR = 40;

  private static boolean loaded;

  private OrToolsNative() {}

  /**
   * @throws UnsatisfiedLinkError when the libraries cannot be loaded or the JDK's C++ runtime is
   *     too old; the worker then fails to start with that message
   */
  public static synchronized void load() {
    if (loaded) {
      return;
    }
    Optional<String> problem = incompatibility();
    if (problem.isPresent()) {
      throw new UnsatisfiedLinkError(problem.get());
    }
    Loader.loadNativeLibraries();
    loaded = true;
  }

  /** Why OR-Tools cannot run in this JVM, or empty when it can. */
  public static Optional<String> incompatibility() {
    if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
      return Optional.empty();
    }
    Path runtime = Path.of(System.getProperty("java.home"), "bin", "msvcp140.dll");
    if (!Files.isRegularFile(runtime)) {
      return Optional.empty();
    }
    try {
      int[] version = fileVersion(Files.readAllBytes(runtime));
      if (version == null) {
        return Optional.empty();
      }
      boolean tooOld =
          version[0] < MIN_MAJOR || (version[0] == MIN_MAJOR && version[1] < MIN_MINOR);
      return tooOld
          ? Optional.of(
              "OR-Tools needs the Visual C++ runtime "
                  + MIN_MAJOR
                  + "."
                  + MIN_MINOR
                  + " or newer, but this JDK loads "
                  + runtime
                  + " version "
                  + version[0]
                  + "."
                  + version[1]
                  + ". Use a JDK built with a newer runtime, or run the solver on Linux.")
          : Optional.empty();
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  /**
   * Major and minor file version from a PE file's {@code VS_FIXEDFILEINFO} (signature 0xFEEF04BD),
   * or null when absent.
   */
  static int[] fileVersion(byte[] pe) {
    ByteBuffer buffer = ByteBuffer.wrap(pe).order(ByteOrder.LITTLE_ENDIAN);
    for (int i = 0; i + 12 <= pe.length; i += 4) {
      if (buffer.getInt(i) == 0xFEEF04BD) {
        int high = buffer.getInt(i + 8);
        return new int[] {high >>> 16, high & 0xFFFF};
      }
    }
    return null;
  }
}
