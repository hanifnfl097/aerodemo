package com.aerodemo.roster.rules.testing;

import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builds a pairing leg by leg. Legs go into the current duty; {@link #nextDuty()} starts a new one.
 * Times are Instants, usually from {@link Wib}.
 */
public final class PairingBuilder {

  private final String code;
  private UUID aircraftType = Ids.A320;
  private String aircraftTypeCode = "A320";
  private UUID base = Ids.CGK;
  private final List<Leg> legs = new ArrayList<>();
  private int dutyNo = 1;

  private PairingBuilder(String code) {
    this.code = code;
  }

  public static PairingBuilder pairing(String code) {
    return new PairingBuilder(code);
  }

  /** CGK-X-CGK in one duty: out at {@code departure}, back after a 45-minute turnaround. */
  public static Pairing roundTrip(String code, Instant departure, Duration blockEachWay) {
    Instant arrival = departure.plus(blockEachWay);
    Instant back = arrival.plus(Duration.ofMinutes(45));
    return pairing(code)
        .leg("CGK", "SUB", departure, arrival)
        .leg("SUB", "CGK", back, back.plus(blockEachWay))
        .build();
  }

  public PairingBuilder aircraft(UUID type, String typeCode) {
    this.aircraftType = type;
    this.aircraftTypeCode = typeCode;
    return this;
  }

  public PairingBuilder basedAt(UUID airport) {
    this.base = airport;
    return this;
  }

  public PairingBuilder leg(String origin, String destination, Instant departure, Instant arrival) {
    int legNo = legs.size() + 1;
    legs.add(
        new Leg(
            Ids.of(code + "-leg-" + legNo),
            "ZX" + legNo,
            origin,
            destination,
            dutyNo,
            legNo,
            departure,
            arrival));
    return this;
  }

  public PairingBuilder nextDuty() {
    dutyNo++;
    return this;
  }

  public Pairing build() {
    return new Pairing(Ids.of("pairing-" + code), code, aircraftType, aircraftTypeCode, base, legs);
  }
}
