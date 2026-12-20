package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks of PRD 15.1, taken inside the caller's transaction and held until it ends.
 *
 * <ul>
 *   <li>Period: a shared lock on the period row, so roster writes run side by side while a status
 *       change (publish, M4) waits for them and they wait for it.
 *   <li>Crew: an exclusive lock on each involved {@code crew_members} row, always in ascending id
 *       order so two writers never deadlock.
 * </ul>
 */
@Component
public class RosterLocks {

  private final RosterPeriodRepository periods;
  private final CrewMemberRepository crewMembers;

  RosterLocks(RosterPeriodRepository periods, CrewMemberRepository crewMembers) {
    this.periods = periods;
    this.crewMembers = crewMembers;
  }

  /** Shared lock on the period; NOT_FOUND when it does not exist. */
  @Transactional(propagation = Propagation.MANDATORY)
  public RosterPeriod lockPeriod(UUID periodId) {
    return periods.findForRosterWrite(periodId).orElseThrow(ApiException::notFound);
  }

  /** Exclusive locks on the crew rows, one at a time in ascending id order; nulls are skipped. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockCrew(Collection<UUID> crewMemberIds) {
    crewMemberIds.stream()
        .filter(Objects::nonNull)
        .distinct()
        .sorted()
        .forEach(crewMembers::lockForRosterWrite);
  }

  /** PRD 13.4: flights and pairings change only while the period is DRAFT (rule 6 of PRD 7.4). */
  public static void requireDraft(RosterPeriod period) {
    if (period.getStatus() != PeriodStatus.DRAFT) {
      throw ApiException.periodNotEditable();
    }
  }
}
