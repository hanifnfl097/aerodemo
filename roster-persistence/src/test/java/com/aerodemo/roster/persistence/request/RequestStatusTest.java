package com.aerodemo.roster.persistence.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.rules.AbsenceType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** PRD 16: state machines of leave requests, swap requests and solver runs. */
class RequestStatusTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant AT = Instant.parse("2027-01-05T03:15:00Z");

  @ParameterizedTest
  @EnumSource(LeaveStatus.class)
  void leaveMovesOnlyOutOfPending(LeaveStatus from) {
    for (LeaveStatus to : LeaveStatus.values()) {
      boolean expected = from == LeaveStatus.PENDING && to != LeaveStatus.PENDING;
      assertThat(from.canMoveTo(to)).as("%s -> %s", from, to).isEqualTo(expected);
    }
  }

  @ParameterizedTest
  @EnumSource(SwapStatus.class)
  void swapFollowsPrdSixteen(SwapStatus from) {
    Set<SwapStatus> allowed =
        switch (from) {
          case PENDING_PEER ->
              EnumSet.of(
                  SwapStatus.PENDING_SCHEDULER,
                  SwapStatus.REJECTED,
                  SwapStatus.CANCELLED,
                  SwapStatus.EXPIRED);
          case PENDING_SCHEDULER ->
              EnumSet.of(
                  SwapStatus.APPROVED,
                  SwapStatus.REJECTED,
                  SwapStatus.CANCELLED,
                  SwapStatus.EXPIRED);
          default -> EnumSet.noneOf(SwapStatus.class);
        };
    for (SwapStatus to : SwapStatus.values()) {
      assertThat(from.canMoveTo(to)).as("%s -> %s", from, to).isEqualTo(allowed.contains(to));
    }
    assertThat(from.isOpen()).isEqualTo(!allowed.isEmpty());
  }

  @ParameterizedTest
  @EnumSource(SolverRunStatus.class)
  void solverRunNeverLeavesAFinalState(SolverRunStatus from) {
    Set<SolverRunStatus> allowed =
        switch (from) {
          case QUEUED -> EnumSet.of(SolverRunStatus.RUNNING, SolverRunStatus.CANCELLED);
          case RUNNING ->
              EnumSet.of(
                  SolverRunStatus.SUCCEEDED,
                  SolverRunStatus.INFEASIBLE,
                  SolverRunStatus.TIMEOUT,
                  SolverRunStatus.FAILED,
                  SolverRunStatus.CANCELLED);
          default -> EnumSet.noneOf(SolverRunStatus.class);
        };
    for (SolverRunStatus to : SolverRunStatus.values()) {
      assertThat(from.canMoveTo(to)).as("%s -> %s", from, to).isEqualTo(allowed.contains(to));
    }
    assertThat(from.isActive())
        .isEqualTo(from == SolverRunStatus.QUEUED || from == SolverRunStatus.RUNNING);
  }

  @Test
  void leaveRequestRecordsTheDecision() {
    LeaveRequest leave = leave();
    leave.decide(LeaveStatus.REJECTED, USER, AT, "Periode sibuk");

    assertThat(leave.getStatus()).isEqualTo(LeaveStatus.REJECTED);
    assertThat(leave.getDecidedBy()).isEqualTo(USER);
    assertThat(leave.getDecidedAt()).isEqualTo(AT);
    assertThat(leave.getDecisionNote()).isEqualTo("Periode sibuk");
    assertThatThrownBy(leave::cancel).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> leave().decide(LeaveStatus.CANCELLED, USER, AT, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void sickLeaveAndReversedRangesAreNotRequests() {
    LocalDate day = LocalDate.of(2027, 2, 10);
    assertThatThrownBy(() -> new LeaveRequest(USER, AbsenceType.SICK, day, day, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LeaveRequest(USER, AbsenceType.OTHER, day, day.minusDays(1), null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void swapAcceptKeepsDecisionFieldsEmpty() {
    SwapRequest swap =
        new SwapRequest(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            null,
            null,
            "{}",
            AT.plusSeconds(60));
    swap.moveTo(SwapStatus.PENDING_SCHEDULER, USER, AT, null);
    assertThat(swap.getDecidedAt()).isNull();

    swap.moveTo(SwapStatus.APPROVED, USER, AT, "ok");
    assertThat(swap.getDecidedBy()).isEqualTo(USER);
    assertThat(swap.getDecisionNote()).isEqualTo("ok");
    assertThatThrownBy(() -> swap.moveTo(SwapStatus.CANCELLED, USER, AT, null))
        .isInstanceOf(IllegalStateException.class);
  }

  private static LeaveRequest leave() {
    LocalDate start = LocalDate.of(2027, 2, 10);
    return new LeaveRequest(USER, AbsenceType.ANNUAL_LEAVE, start, start.plusDays(2), "Liburan");
  }
}
