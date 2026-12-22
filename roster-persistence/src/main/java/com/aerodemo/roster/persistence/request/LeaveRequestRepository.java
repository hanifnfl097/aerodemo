package com.aerodemo.roster.persistence.request;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeaveRequestRepository
    extends JpaRepository<LeaveRequest, UUID>, JpaSpecificationExecutor<LeaveRequest> {

  /** True when the crew member has a request in {@code status} overlapping the inclusive range. */
  @Query(
      "select count(l) > 0 from LeaveRequest l where l.crewMemberId = :crew and l.status = :status"
          + " and l.startDate <= :end and l.endDate >= :start")
  boolean existsOverlapping(
      @Param("crew") UUID crewMemberId,
      @Param("status") LeaveStatus status,
      @Param("start") LocalDate start,
      @Param("end") LocalDate end);
}
