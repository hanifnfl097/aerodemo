package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.crew.CrewDtos.AbsenceRequest;
import com.aerodemo.roster.api.crew.CrewDtos.AbsenceResponse;
import com.aerodemo.roster.api.crew.CrewDtos.CredentialRequest;
import com.aerodemo.roster.api.crew.CrewDtos.CredentialResponse;
import com.aerodemo.roster.api.crew.CrewDtos.QualificationRequest;
import com.aerodemo.roster.api.crew.CrewDtos.QualificationResponse;
import com.aerodemo.roster.persistence.crew.CrewAbsence;
import com.aerodemo.roster.persistence.crew.CrewAbsenceRepository;
import com.aerodemo.roster.persistence.crew.CrewCredential;
import com.aerodemo.roster.persistence.crew.CrewCredentialRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewQualification;
import com.aerodemo.roster.persistence.crew.CrewQualificationRepository;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Qualifications, credentials and absences of one crew member (PRD 13.3). */
@Service
public class CrewRecordsService {

  private static final Logger log = LoggerFactory.getLogger(CrewRecordsService.class);

  /** Open ends of an absence filter; inside the PostgreSQL date range. */
  private static final LocalDate FIRST_DAY = LocalDate.of(1, 1, 1);

  private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);

  private final CrewMemberService crewMembers;
  private final CrewQualificationRepository qualifications;
  private final CrewCredentialRepository credentials;
  private final CrewAbsenceRepository absences;
  private final AircraftTypeRepository aircraftTypes;
  private final CrewMapper mapper;
  private final RosterProperties properties;
  private final AuditService audit;
  private final Clock clock;

  public CrewRecordsService(
      CrewMemberService crewMembers,
      CrewQualificationRepository qualifications,
      CrewCredentialRepository credentials,
      CrewAbsenceRepository absences,
      AircraftTypeRepository aircraftTypes,
      CrewMapper mapper,
      RosterProperties properties,
      AuditService audit,
      Clock clock) {
    this.crewMembers = crewMembers;
    this.qualifications = qualifications;
    this.credentials = credentials;
    this.absences = absences;
    this.aircraftTypes = aircraftTypes;
    this.mapper = mapper;
    this.properties = properties;
    this.audit = audit;
    this.clock = clock;
  }

  // ---- qualifications ----

  @Transactional(readOnly = true)
  public List<QualificationResponse> qualifications(UUID crewMemberId, CurrentUser caller) {
    CrewMember crew = crewMembers.findVisible(crewMemberId, caller);
    return qualifications.findByCrewMemberIdOrderByValidFromAsc(crew.getId()).stream()
        .map(mapper::toResponse)
        .toList();
  }

  @Transactional
  public QualificationResponse addQualification(UUID crewMemberId, QualificationRequest request) {
    CrewMember crew = crewMembers.find(crewMemberId);
    if (!aircraftTypes.existsById(request.aircraftTypeId())) {
      throw ApiException.invalid("aircraftTypeId", "aircraftTypeNotFound");
    }
    if (request.validUntil() != null && !request.validUntil().isAfter(request.validFrom())) {
      throw ApiException.invalid("validUntil", "validUntilNotAfterValidFrom");
    }
    CrewQualification saved =
        qualifications.saveAndFlush(
            new CrewQualification(
                crew.getId(), request.aircraftTypeId(), request.validFrom(), request.validUntil()));
    QualificationResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.QUALIFICATION_ADDED, crew.getId(), null, null, response);
    log.info("QUALIFICATION_ADDED employeeNo={}", crew.getEmployeeNo());
    return response;
  }

  @Transactional
  public void deleteQualification(UUID crewMemberId, UUID qualificationId, long expectedVersion) {
    CrewMember crew = crewMembers.find(crewMemberId);
    CrewQualification qualification =
        qualifications
            .findByIdAndCrewMemberId(qualificationId, crew.getId())
            .orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, qualification.getVersion());
    audit.record(
        AuditAction.QUALIFICATION_REMOVED,
        crew.getId(),
        null,
        mapper.toResponse(qualification),
        null);
    qualifications.delete(qualification);
    qualifications.flush();
    log.info("QUALIFICATION_DELETED employeeNo={}", crew.getEmployeeNo());
  }

  // ---- credentials ----

  @Transactional(readOnly = true)
  public List<CredentialResponse> credentials(UUID crewMemberId, CurrentUser caller) {
    CrewMember crew = crewMembers.findVisible(crewMemberId, caller);
    LocalDate today = today();
    return credentials.findByCrewMemberIdOrderByTypeAscValidUntilAsc(crew.getId()).stream()
        .map(c -> mapper.toResponse(c, today))
        .toList();
  }

  @Transactional
  public CredentialResponse addCredential(UUID crewMemberId, CredentialRequest request) {
    CrewMember crew = crewMembers.find(crewMemberId);
    checkCredentialRange(request);
    CrewCredential saved =
        credentials.saveAndFlush(
            new CrewCredential(
                crew.getId(),
                request.type(),
                request.validFrom(),
                request.validUntil(),
                blankToNull(request.referenceNo())));
    CredentialResponse response = mapper.toResponse(saved, today());
    audit.record(AuditAction.CREDENTIAL_CREATED, crew.getId(), null, null, response);
    log.info("CREDENTIAL_ADDED employeeNo={} type={}", crew.getEmployeeNo(), saved.getType());
    return response;
  }

  @Transactional
  public CredentialResponse updateCredential(
      UUID crewMemberId, UUID credentialId, long expectedVersion, CredentialRequest request) {
    CrewMember crew = crewMembers.find(crewMemberId);
    CrewCredential credential =
        credentials
            .findByIdAndCrewMemberId(credentialId, crew.getId())
            .orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, credential.getVersion());
    checkCredentialRange(request);
    CredentialResponse before = mapper.toResponse(credential, today());
    credential.update(
        request.type(),
        request.validFrom(),
        request.validUntil(),
        blankToNull(request.referenceNo()));
    CrewCredential saved = credentials.saveAndFlush(credential);
    CredentialResponse response = mapper.toResponse(saved, today());
    audit.record(AuditAction.CREDENTIAL_UPDATED, crew.getId(), null, before, response);
    log.info("CREDENTIAL_UPDATED employeeNo={} type={}", crew.getEmployeeNo(), saved.getType());
    return response;
  }

  // ---- absences ----

  @Transactional(readOnly = true)
  public List<AbsenceResponse> absences(
      UUID crewMemberId, LocalDate from, LocalDate to, CurrentUser caller) {
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    CrewMember crew = crewMembers.findVisible(crewMemberId, caller);
    return absences
        .findOverlapping(crew.getId(), from == null ? FIRST_DAY : from, to == null ? LAST_DAY : to)
        .stream()
        .map(mapper::toResponse)
        .toList();
  }

  /** Overlap with another absence of the same crew is rejected by the database (23P01). */
  @Transactional
  public AbsenceResponse addAbsence(UUID crewMemberId, AbsenceRequest request) {
    CrewMember crew = crewMembers.find(crewMemberId);
    if (request.endDate().isBefore(request.startDate())) {
      throw ApiException.invalid("endDate", "endDateBeforeStartDate");
    }
    CrewAbsence saved =
        absences.saveAndFlush(
            new CrewAbsence(
                crew.getId(),
                request.type(),
                request.startDate(),
                request.endDate(),
                null,
                blankToNull(request.note())));
    AbsenceResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.ABSENCE_CREATED, crew.getId(), null, null, response);
    log.info("ABSENCE_ADDED employeeNo={} type={}", crew.getEmployeeNo(), saved.getType());
    return response;
  }

  @Transactional
  public void deleteAbsence(UUID crewMemberId, UUID absenceId, long expectedVersion) {
    CrewMember crew = crewMembers.find(crewMemberId);
    CrewAbsence absence =
        absences
            .findByIdAndCrewMemberId(absenceId, crew.getId())
            .orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, absence.getVersion());
    // An absence from an approved leave follows its request; it is not removed by hand (ADR 0002).
    if (absence.getLeaveRequestId() != null) {
      throw ApiException.stateTransitionInvalid();
    }
    audit.record(AuditAction.ABSENCE_DELETED, crew.getId(), null, mapper.toResponse(absence), null);
    absences.delete(absence);
    absences.flush();
    log.info("ABSENCE_DELETED employeeNo={}", crew.getEmployeeNo());
  }

  private static void checkCredentialRange(CredentialRequest request) {
    if (!request.validUntil().isAfter(request.validFrom())) {
      throw ApiException.invalid("validUntil", "validUntilNotAfterValidFrom");
    }
  }

  /** Today in roster.calendar-zone (PRD 5); validity dates are calendar dates in that zone. */
  private LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), properties.calendarZone());
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
