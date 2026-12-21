package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.Wib.jan;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Engine;
import com.aerodemo.roster.rules.testing.PairingBuilder;
import com.aerodemo.roster.rules.testing.Properties;
import com.aerodemo.roster.rules.testing.SnapshotBuilder;
import com.aerodemo.roster.rules.testing.TestRules;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.jetCheck.Generator;
import org.junit.jupiter.api.Test;

/**
 * Properties 1 to 5 of PRD 20, with jetCheck (ADR 0002 item 8). Each run prints its seed; rerun a
 * failure with {@code -Dproperty.seed=<seed>}.
 */
class RuleEnginePropertiesTest {

  private static final List<Crew> CREW =
      List.of(
          CrewBuilder.captain("AD-1001").build(),
          CrewBuilder.firstOfficer("AD-1007").build(),
          CrewBuilder.attendant("AD-1017").build());

  /** A random pairing: one or two duties of one to three legs, somewhere in January. */
  private static final Generator<Pairing> PAIRINGS =
      Generator.from(
          env -> {
            String code = "P-" + env.generate(Generator.integers(0, 1_000_000));
            PairingBuilder builder = pairing(code);
            int duties = env.generate(Generator.integers(1, 2));
            Instant cursor =
                jan(
                    env.generate(Generator.integers(1, 28)),
                    env.generate(Generator.integers(0, 20)),
                    env.generate(Generator.sampledFrom(0, 15, 30, 45)));
            for (int duty = 0; duty < duties; duty++) {
              if (duty > 0) {
                builder.nextDuty();
                cursor =
                    cursor.plus(Duration.ofMinutes(env.generate(Generator.integers(600, 1200))));
              }
              int legs = env.generate(Generator.integers(1, 3));
              for (int leg = 0; leg < legs; leg++) {
                Instant arrival =
                    cursor.plus(Duration.ofMinutes(env.generate(Generator.integers(45, 240))));
                builder.leg("CGK", "SUB", cursor, arrival);
                cursor = arrival.plus(Duration.ofMinutes(env.generate(Generator.integers(30, 90))));
              }
            }
            return builder.build();
          });

  /** A random roster of up to eight pairings; each crew member takes each pairing or not. */
  private static final Generator<RosterSnapshot> ROSTERS =
      Generator.from(
          env -> {
            SnapshotBuilder builder = SnapshotBuilder.snapshot().crew(CREW.toArray(Crew[]::new));
            int count = env.generate(Generator.integers(1, 8));
            Set<String> codes = new java.util.HashSet<>();
            for (int i = 0; i < count; i++) {
              Pairing pairing = env.generate(PAIRINGS);
              if (!codes.add(pairing.code())) {
                continue;
              }
              builder.pairing(pairing);
              for (Crew member : CREW) {
                if (env.generate(Generator.booleans())) {
                  builder.assign(member, pairing);
                }
              }
            }
            return builder.build();
          });

  private static List<Violation> ofCrew(List<Violation> violations, UUID crewId) {
    return violations.stream().filter(v -> crewId.equals(v.crewId())).toList();
  }

  @Test
  void deterministicWhateverTheAssignmentOrder() {
    Properties.forAll(
        "1 deterministic",
        Generator.zipWith(ROSTERS, Generator.integers(), (s, seed) -> List.of(s, seed)),
        pair -> {
          RosterSnapshot snapshot = (RosterSnapshot) pair.get(0);
          List<Assignment> shuffled = new ArrayList<>(snapshot.assignments());
          Collections.shuffle(shuffled, new Random((Integer) pair.get(1)));
          RosterSnapshot reordered =
              new RosterSnapshot(
                  snapshot.crew(),
                  snapshot.pairings(),
                  shuffled,
                  snapshot.complementByAircraftType(),
                  snapshot.airportCodes());
          return Engine.validate(snapshot).equals(Engine.validate(reordered));
        });
  }

  @Test
  void crewMembersAreIndependent() {
    Properties.forAll(
        "2 independent crew",
        Generator.zipWith(ROSTERS, Generator.sampledFrom(CREW), (s, c) -> List.of(s, c)),
        pair -> {
          RosterSnapshot snapshot = (RosterSnapshot) pair.get(0);
          Crew removed = (Crew) pair.get(1);
          List<UUID> ids =
              snapshot.assignments().stream()
                  .filter(a -> a.crewId().equals(removed.id()))
                  .map(Assignment::id)
                  .toList();
          RosterSnapshot without = snapshot.with(List.of(), ids);
          for (Crew other : CREW) {
            if (!other.equals(removed)
                && !ofCrew(Engine.validate(snapshot), other.id())
                    .equals(ofCrew(Engine.validate(without), other.id()))) {
              return false;
            }
          }
          return true;
        });
  }

  /**
   * Property 3, read as: for a crew member without errors, dropping one of their assignments brings
   * no violation code they did not already have. (When errors exist, dropping a duty can turn two
   * short rests into one reduced rest, which is a different code but not a worse roster.)
   */
  @Test
  void removingAnAssignmentAddsNoViolation() {
    Properties.forAll(
        "3 removal",
        Generator.zipWith(ROSTERS, Generator.integers(0, 100), (s, i) -> List.of(s, i)),
        pair -> {
          RosterSnapshot snapshot = (RosterSnapshot) pair.get(0);
          if (snapshot.assignments().isEmpty()) {
            return true;
          }
          Assignment dropped =
              snapshot.assignments().get((Integer) pair.get(1) % snapshot.assignments().size());
          List<Violation> before = ofCrew(Engine.validate(snapshot), dropped.crewId());
          if (before.stream().anyMatch(v -> v.severity() == Severity.ERROR)) {
            return true;
          }
          List<Violation> after =
              ofCrew(
                  Engine.validate(snapshot.with(List.of(), List.of(dropped.id()))),
                  dropped.crewId());
          Set<String> codesBefore =
              before.stream().map(Violation::code).collect(Collectors.toSet());
          return after.stream().map(Violation::code).allMatch(codesBefore::contains);
        });
  }

  @Test
  void oneMinuteAboveALimitTurnsPassIntoViolation() {
    Crew captain = CREW.getFirst();
    Properties.forAll(
        "4 boundary",
        Generator.integers(60, 1200),
        minutes -> {
          Duration limit = Duration.ofMinutes(minutes);
          // FDP: report 60 min before, release 30 min after; span = limit - 90 min.
          Instant departure = jan(10, 0, 0);
          Instant atLimit = departure.plus(limit).minus(Duration.ofMinutes(90));
          List<String> passing =
              Engine.codes(
                  SnapshotBuilder.snapshot()
                      .assign(captain, pairing("P").leg("CGK", "SUB", departure, atLimit).build())
                      .build(),
                  TestRules.withFdpMax(limit),
                  captain);
          List<String> failing =
              Engine.codes(
                  SnapshotBuilder.snapshot()
                      .assign(
                          captain,
                          pairing("P")
                              .leg("CGK", "SUB", departure, atLimit.plus(Duration.ofMinutes(1)))
                              .build())
                      .build(),
                  TestRules.withFdpMax(limit),
                  captain);
          return !passing.contains("FDP_EXCEEDED") && failing.contains("FDP_EXCEEDED");
        });
  }

  @Test
  void dutiesReleaseAfterReportAndFlyWithinTheirFdp() {
    Properties.forAll(
        "5 duties",
        PAIRINGS,
        pairing -> {
          for (RoleGroup group : RoleGroup.values()) {
            for (Duty duty :
                DutyCalculator.duties(pairing, group, TestRules.defaults().duty(), null)) {
              if (!duty.release().isAfter(duty.report())
                  || duty.flightTime().compareTo(duty.fdp()) > 0) {
                return false;
              }
            }
          }
          return true;
        });
  }
}
