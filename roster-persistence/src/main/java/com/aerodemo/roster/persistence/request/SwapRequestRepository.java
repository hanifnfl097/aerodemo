package com.aerodemo.roster.persistence.request;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SwapRequestRepository
    extends JpaRepository<SwapRequest, UUID>, JpaSpecificationExecutor<SwapRequest> {

  /** Open requests whose deadline has passed, oldest deadline first (swap-expiry job). */
  List<SwapRequest> findByStatusInAndExpiresAtLessThanEqualOrderByExpiresAt(
      Collection<SwapStatus> statuses, Instant now);

  /** True while an open request names the assignment, as requester or counter assignment. */
  @Query(
      "select count(s) > 0 from SwapRequest s where (s.requesterAssignmentId = :assignment"
          + " or s.counterAssignmentId = :assignment) and s.status in :statuses")
  boolean existsForAssignmentInStatus(
      @Param("assignment") UUID assignmentId, @Param("statuses") Collection<SwapStatus> statuses);
}
