package com.aerodemo.roster.api.pairing;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.pairing.PairingDtos.CandidateResponse;
import com.aerodemo.roster.api.pairing.PairingDtos.LegsRequest;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingDetailResponse;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingRequest;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingResponse;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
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

@RestController
@RequestMapping("/pairings")
@Tag(name = "pairings")
class PairingController {

  private final PairingService service;

  PairingController(PairingService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar pairing",
      description =
          "from/to memilih pairing yang rentangnya beririsan dengan [from, to). unfilled=true:"
              + " komplemen belum penuh. Kru hanya melihat pairing periode PUBLISHED yang ditugaskan kepadanya. Urutan:"
              + " spanStart, code.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<PairingResponse> list(
      @RequestParam(required = false) UUID periodId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(required = false) Boolean unfilled,
      @ParameterObject @Valid PageQuery page) {
    return service.list(periodId, from, to, unfilled, page, CurrentUser.get());
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Membuat pairing",
      description =
          "Leg harus memenuhi aturan PRD 7.4; PAIRING_INVALID menyebut setiap aturan yang"
              + " dilanggar di details. Hanya pada periode DRAFT.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PAIRING_INVALID,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<PairingResponse> create(@Valid @RequestBody PairingRequest request) {
    PairingResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/pairings/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Detail pairing",
      description =
          "Leg dengan detail penerbangan, duty kokpit dan kabin (report dan release dari"
              + " roster.duty), komplemen, dan penugasan terisi.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<PairingDetailResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id, CurrentUser.get()));
  }

  @PutMapping("/{id}/legs")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Mengganti seluruh leg pairing",
      description =
          "Span penugasan yang ada ikut dihitung ulang dan kru terkait divalidasi ulang;"
              + " tumpang tindih atau ERROR membatalkan perubahan dengan PAIRING_INVALID beserta"
              + " violations.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PAIRING_INVALID,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<PairingResponse> replaceLegs(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody LegsRequest request) {
    return ETags.ok(service.replaceLegs(id, ETags.expectedVersion(ifMatch), request.legs()));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Menghapus pairing",
      description = "Hanya bila tanpa penugasan dan periode DRAFT. Penerbangannya tetap ada.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  void delete(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    service.delete(id, ETags.expectedVersion(ifMatch));
  }

  @GetMapping("/{id}/candidates")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Kandidat kru untuk slot kosong pertama atau slot tertentu",
      description =
          "Kru aktif berposisi itu yang belum ada di pairing, dengan hasil validasi dry-run."
              + " Tanpa slotNo: slot kosong pertama, daftar kosong bila posisi itu sudah penuh."
              + " Dengan slotNo (sejak v1.2.0): slot itu; bila terisi, setiap kandidat dinilai"
              + " sebagai pengganti penghuninya, sama dengan PUT /assignments/{id}."
              + " Urutan: layak dulu; lalu kru kokpit menurut sisa batas jam terkecil (7 hari,"
              + " bulan, tahun) sesudah pairing ditambahkan, dari yang terbanyak; lalu employeeNo.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  List<CandidateResponse> candidates(
      @PathVariable UUID id,
      @Parameter(required = true) @RequestParam Position position,
      @Parameter(description = "Nomor slot, 1 sampai jumlah komplemen posisi itu (sejak v1.2.0)")
          @RequestParam(required = false)
          @Min(1)
          Integer slotNo) {
    return service.candidates(id, position, slotNo);
  }
}
