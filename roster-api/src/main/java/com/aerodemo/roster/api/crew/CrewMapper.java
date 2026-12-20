package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.crew.CrewDtos.AbsenceResponse;
import com.aerodemo.roster.api.crew.CrewDtos.CredentialResponse;
import com.aerodemo.roster.api.crew.CrewDtos.CrewMemberResponse;
import com.aerodemo.roster.api.crew.CrewDtos.QualificationResponse;
import com.aerodemo.roster.persistence.crew.CrewAbsence;
import com.aerodemo.roster.persistence.crew.CrewCredential;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewQualification;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.mapstruct.Mapper;

@Mapper
interface CrewMapper {

  CrewMemberResponse toResponse(CrewMember crewMember);

  QualificationResponse toResponse(CrewQualification qualification);

  AbsenceResponse toResponse(CrewAbsence absence);

  /**
   * @param today the current date in {@code roster.calendar-zone}
   */
  default CredentialResponse toResponse(CrewCredential credential, LocalDate today) {
    return new CredentialResponse(
        credential.getId(),
        credential.getType(),
        credential.getValidFrom(),
        credential.getValidUntil(),
        credential.getReferenceNo(),
        ChronoUnit.DAYS.between(today, credential.getValidUntil()),
        credential.getVersion());
  }
}
