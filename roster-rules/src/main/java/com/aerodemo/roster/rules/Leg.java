package com.aerodemo.roster.rules;

import java.time.Instant;
import java.util.UUID;

/** One flight inside a pairing (PRD 9). Origin and destination are airport codes. */
public record Leg(
    UUID flightId,
    String flightNo,
    String origin,
    String destination,
    int dutyNo,
    int legNo,
    Instant departure,
    Instant arrival) {}
