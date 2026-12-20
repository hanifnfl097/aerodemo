package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodRequest;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodResponse;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roster periods (PRD 13.4). Publish, reopen, archive, summary and violations arrive in M4. */
@Service
public class PeriodService {

  static final Map<String, String> SORTS =
      Map.of("startDate", "startDate", "name", "name", "status", "status");

  private final RosterPeriodRepository periods;
  private final AuditService audit;

  public PeriodService(RosterPeriodRepository periods, AuditService audit) {
    this.periods = periods;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public PageResponse<PeriodResponse> list(
      PeriodStatus status, PageQuery page, CurrentUser caller) {
    Specification<RosterPeriod> spec = Specification.unrestricted();
    if (caller.isCrew()) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), PeriodStatus.PUBLISHED));
    }
    if (status != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
    }
    return PageResponse.of(
        periods.findAll(spec, page.toPageable(SORTS, Sort.by("startDate"))), PeriodResponse::of);
  }

  @Transactional(readOnly = true)
  public PeriodResponse get(UUID id, CurrentUser caller) {
    return PeriodResponse.of(findVisible(id, caller));
  }

  /** Overlap with another period is rejected by {@code ex_period_no_overlap} (DUPLICATE). */
  @Transactional
  public PeriodResponse create(PeriodRequest request) {
    if (request.endDate().isBefore(request.startDate())) {
      throw ApiException.invalid("endDate", "endDateBeforeStartDate");
    }
    String name = request.name().trim();
    if (periods.findByName(name).isPresent()) {
      throw ApiException.duplicate();
    }
    RosterPeriod saved =
        periods.saveAndFlush(new RosterPeriod(name, request.startDate(), request.endDate()));
    PeriodResponse response = PeriodResponse.of(saved);
    audit.record(AuditAction.PERIOD_CREATED, saved.getId(), saved.getId(), null, response);
    return response;
  }

  /** Crew see only PUBLISHED periods; anything else is NOT_FOUND (PRD 13.4, 14). */
  RosterPeriod findVisible(UUID id, CurrentUser caller) {
    RosterPeriod period = periods.findById(id).orElseThrow(ApiException::notFound);
    if (caller.isCrew() && period.getStatus() != PeriodStatus.PUBLISHED) {
      throw ApiException.notFound();
    }
    return period;
  }
}
