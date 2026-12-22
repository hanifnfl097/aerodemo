package com.aerodemo.roster.persistence.request;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SwapRequestRepository
    extends JpaRepository<SwapRequest, UUID>, JpaSpecificationExecutor<SwapRequest> {

  /** Open requests whose deadline has passed, oldest deadline first (swap-expiry job). */
  List<SwapRequest> findByStatusInAndExpiresAtLessThanEqualOrderByExpiresAt(
      Collection<SwapStatus> statuses, Instant now);
}
