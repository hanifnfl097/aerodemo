package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Merges overlapping violating windows into one occurrence (PRD 9 guarantee 4): within a group of
 * windows that overlap each other, the worst one (largest value, then earliest) represents it.
 */
public final class WindowMerger {

  /** A window and the value measured in it. */
  public record Window(Instant start, Instant end, Duration value) {}

  private WindowMerger() {}

  /** The worst window of each group of overlapping windows, in time order. */
  public static List<Window> worstPerGroup(List<Window> windows) {
    List<Window> sorted = new ArrayList<>(windows);
    sorted.sort(Comparator.comparing(Window::start).thenComparing(Window::end));
    List<Window> result = new ArrayList<>();
    Window worst = null;
    Instant groupEnd = null;
    for (Window window : sorted) {
      if (worst != null && window.start().isBefore(groupEnd)) {
        if (window.value().compareTo(worst.value()) > 0) {
          worst = window;
        }
        if (window.end().isAfter(groupEnd)) {
          groupEnd = window.end();
        }
      } else {
        if (worst != null) {
          result.add(worst);
        }
        worst = window;
        groupEnd = window.end();
      }
    }
    if (worst != null) {
      result.add(worst);
    }
    return result;
  }
}
