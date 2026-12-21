package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.crew.CrewDtos.CrewMemberRequest;
import com.aerodemo.roster.api.crew.CrewDtos.CrewMemberResponse;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CrewMemberService {

  private static final Logger log = LoggerFactory.getLogger(CrewMemberService.class);

  static final Map<String, String> SORTS =
      Map.of(
          "employeeNo", "employeeNo",
          "fullName", "fullName",
          "position", "position",
          "hiredOn", "hiredOn");

  private final CrewMemberRepository crewMembers;
  private final AirportRepository airports;
  private final CrewMapper mapper;
  private final AuditService audit;

  public CrewMemberService(
      CrewMemberRepository crewMembers,
      AirportRepository airports,
      CrewMapper mapper,
      AuditService audit) {
    this.crewMembers = crewMembers;
    this.airports = airports;
    this.mapper = mapper;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public PageResponse<CrewMemberResponse> list(
      CrewStatus status, RoleGroup roleGroup, Position position, String q, PageQuery page) {
    Specification<CrewMember> spec = Specification.unrestricted();
    if (status != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
    }
    if (roleGroup != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("roleGroup"), roleGroup));
    }
    if (position != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("position"), position));
    }
    if (q != null && !q.isBlank()) {
      String like = "%" + escapeLike(q.trim().toLowerCase(Locale.ROOT)) + "%";
      spec =
          spec.and(
              (root, query, cb) ->
                  cb.or(
                      cb.like(cb.lower(root.get("fullName")), like, '\\'),
                      cb.like(cb.lower(root.get("employeeNo")), like, '\\')));
    }
    return PageResponse.of(
        crewMembers.findAll(spec, page.toPageable(SORTS, Sort.by("employeeNo"))),
        mapper::toResponse);
  }

  @Transactional(readOnly = true)
  public CrewMemberResponse get(UUID id, CurrentUser caller) {
    return mapper.toResponse(findVisible(id, caller));
  }

  @Transactional
  public CrewMemberResponse create(CrewMemberRequest request) {
    validate(request);
    String employeeNo = request.employeeNo().trim();
    if (crewMembers.findByEmployeeNo(employeeNo).isPresent()) {
      throw ApiException.duplicate();
    }
    CrewMember crew =
        new CrewMember(
            employeeNo,
            request.fullName().trim(),
            request.position(),
            request.baseAirportId(),
            Objects.requireNonNullElse(request.status(), CrewStatus.ACTIVE),
            request.hiredOn());
    CrewMember saved = crewMembers.saveAndFlush(crew);
    CrewMemberResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.CREW_CREATED, saved.getId(), null, null, response);
    log.info("CREW_CREATED employeeNo={}", saved.getEmployeeNo());
    return response;
  }

  /**
   * Full update. Setting INACTIVE keeps existing assignments; validation reports CREW_INACTIVE for
   * the crew member (PRD 13.3).
   */
  @Transactional
  public CrewMemberResponse update(UUID id, long expectedVersion, CrewMemberRequest request) {
    validate(request);
    CrewMember crew = crewMembers.findById(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, crew.getVersion());
    CrewMemberResponse before = mapper.toResponse(crew);
    crew.update(
        request.employeeNo().trim(),
        request.fullName().trim(),
        request.position(),
        request.baseAirportId(),
        Objects.requireNonNullElse(request.status(), crew.getStatus()),
        request.hiredOn());
    CrewMember saved = crewMembers.saveAndFlush(crew);
    CrewMemberResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.CREW_UPDATED, saved.getId(), null, before, response);
    log.info("CREW_UPDATED employeeNo={}", saved.getEmployeeNo());
    return response;
  }

  /**
   * Crew member the caller may see: staff see everyone, a crew account only itself. Anything else
   * is NOT_FOUND so the existence of other crew members does not leak (PRD 14).
   */
  CrewMember findVisible(UUID id, CurrentUser caller) {
    if (!caller.canSeeCrew(id)) {
      throw ApiException.notFound();
    }
    return crewMembers.findById(id).orElseThrow(ApiException::notFound);
  }

  /** Existence check for staff-only sub-resource writes. */
  CrewMember find(UUID id) {
    return crewMembers.findById(id).orElseThrow(ApiException::notFound);
  }

  private void validate(CrewMemberRequest request) {
    if (request.position().roleGroup() != request.roleGroup()) {
      throw ApiException.invalid("position", "positionNotInRoleGroup");
    }
    if (!airports.existsById(request.baseAirportId())) {
      throw ApiException.invalid("baseAirportId", "airportNotFound");
    }
  }

  private static String escapeLike(String value) {
    return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
