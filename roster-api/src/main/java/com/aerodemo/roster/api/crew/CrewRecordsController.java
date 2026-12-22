package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.crew.CrewDtos.AbsenceRequest;
import com.aerodemo.roster.api.crew.CrewDtos.AbsenceResponse;
import com.aerodemo.roster.api.crew.CrewDtos.CredentialRequest;
import com.aerodemo.roster.api.crew.CrewDtos.CredentialResponse;
import com.aerodemo.roster.api.crew.CrewDtos.QualificationRequest;
import com.aerodemo.roster.api.crew.CrewDtos.QualificationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sub-resources of one crew member: qualifications, credentials, absences (PRD 13.3). */
@RestController
@RequestMapping("/crew-members/{id}")
@Tag(name = "crew")
class CrewRecordsController {

  private final CrewRecordsService service;

  CrewRecordsController(CrewRecordsService service) {
    this.service = service;
  }

  @GetMapping("/qualifications")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(summary = "Daftar type rating", description = "Kru hanya untuk datanya sendiri.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  List<QualificationResponse> qualifications(@PathVariable UUID id) {
    return service.qualifications(id, CurrentUser.get());
  }

  @PostMapping("/qualifications")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Menambah type rating",
      description =
          "Hanya ADMIN. validUntil boleh kosong (tanpa batas); bila diisi harus setelah validFrom.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<QualificationResponse> addQualification(
      @PathVariable UUID id, @Valid @RequestBody QualificationRequest request) {
    QualificationResponse created = service.addQualification(id, request);
    return ResponseEntity.created(
            URI.create("/api/v1/crew-members/" + id + "/qualifications/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @DeleteMapping("/qualifications/{qualificationId}")
  @PreAuthorize("hasRole('ADMIN')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Menghapus type rating", description = "Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  void deleteQualification(
      @PathVariable UUID id,
      @PathVariable UUID qualificationId,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    service.deleteQualification(id, qualificationId, ETags.expectedVersion(ifMatch));
  }

  @GetMapping("/credentials")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar kredensial beserta daysUntilExpiry",
      description = "Kru hanya untuk datanya sendiri.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  List<CredentialResponse> credentials(@PathVariable UUID id) {
    return service.credentials(id, CurrentUser.get());
  }

  @PostMapping("/credentials")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Menambah kredensial",
      description = "Hanya ADMIN. validUntil wajib dan harus setelah validFrom.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  ResponseEntity<CredentialResponse> addCredential(
      @PathVariable UUID id, @Valid @RequestBody CredentialRequest request) {
    CredentialResponse created = service.addCredential(id, request);
    return ResponseEntity.created(
            URI.create("/api/v1/crew-members/" + id + "/credentials/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @PutMapping("/credentials/{credentialId}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Memperbarui kredensial",
      description = "Misalnya perpanjangan. Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<CredentialResponse> updateCredential(
      @PathVariable UUID id,
      @PathVariable UUID credentialId,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody CredentialRequest request) {
    return ETags.ok(
        service.updateCredential(id, credentialId, ETags.expectedVersion(ifMatch), request));
  }

  @GetMapping("/absences")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar absensi",
      description = "Absensi yang bersinggungan dengan [from, to], keduanya inklusif.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  List<AbsenceResponse> absences(
      @PathVariable UUID id,
      @Parameter(example = "2027-01-01") @RequestParam(required = false) LocalDate from,
      @Parameter(example = "2027-01-31") @RequestParam(required = false) LocalDate to) {
    return service.absences(id, from, to, CurrentUser.get());
  }

  @PostMapping("/absences")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Menambah absensi manual",
      description = "Tumpang tindih dengan absensi lain milik kru yang sama: DUPLICATE_RESOURCE.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<AbsenceResponse> addAbsence(
      @PathVariable UUID id, @Valid @RequestBody AbsenceRequest request) {
    AbsenceResponse created = service.addAbsence(id, request);
    return ResponseEntity.created(
            URI.create("/api/v1/crew-members/" + id + "/absences/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @DeleteMapping("/absences/{absenceId}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Menghapus absensi manual",
      description =
          "Wajib If-Match. Absensi dari cuti yang disetujui tidak bisa dihapus di sini: 409"
              + " STATE_TRANSITION_INVALID.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.PRECONDITION_REQUIRED
  })
  void deleteAbsence(
      @PathVariable UUID id,
      @PathVariable UUID absenceId,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    service.deleteAbsence(id, absenceId, ETags.expectedVersion(ifMatch));
  }
}
