package com.aerodemo.roster.api.solver;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.solver.SolverDtos.AcceptRequest;
import com.aerodemo.roster.api.solver.SolverDtos.AcceptResponse;
import com.aerodemo.roster.api.solver.SolverDtos.SolverRunRequest;
import com.aerodemo.roster.api.solver.SolverDtos.SolverRunResponse;
import com.aerodemo.roster.api.solver.SolverDtos.SuggestionsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD 13.10: scheduler-only solver runs. */
@RestController
@Tag(name = "solver")
class SolverController {

  private final SolverRunService service;

  SolverController(SolverRunService service) {
    this.service = service;
  }

  @PostMapping("/roster-periods/{periodId}/solver-runs")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Meminta solver run",
      description =
          "Mengantrekan run untuk periode DRAFT; worker solver mengambilnya. Body boleh kosong:"
              + " timeLimitSeconds 60, lockExisting true, weights.fairness 5. Mendukung"
              + " Idempotency-Key. 202 dengan status QUEUED.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.SOLVER_RUN_ACTIVE,
    ErrorCode.IDEMPOTENCY_KEY_REUSED
  })
  ResponseEntity<SolverRunResponse> request(
      @PathVariable UUID periodId,
      @Parameter(description = "Kunci idempotensi dari klien")
          @RequestHeader(name = IdempotencyService.HEADER, required = false)
          String idempotencyKey,
      @Valid @RequestBody(required = false) SolverRunRequest request) {
    Outcome<SolverRunResponse> outcome = service.request(periodId, request, idempotencyKey);
    SolverRunResponse body = outcome.body();
    ResponseEntity.BodyBuilder response =
        ResponseEntity.accepted()
            .location(URI.create("/api/v1/solver-runs/" + body.id()))
            .eTag(ETags.of(body.version()));
    if (outcome.replayed()) {
      response.header(IdempotencyService.REPLAYED_HEADER, "true");
    }
    return response.body(body);
  }

  @GetMapping("/roster-periods/{periodId}/solver-runs")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(summary = "Riwayat solver run periode", description = "Terbaru dulu.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  List<SolverRunResponse> history(@PathVariable UUID periodId) {
    return service.history(periodId);
  }

  @GetMapping("/solver-runs/{id}")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Detail solver run",
      description = "Status, params, stats (PRD 17.5), jumlah usulan, dan errorMessage.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<SolverRunResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @GetMapping("/solver-runs/{id}/suggestions")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Usulan solver run",
      description =
          "Usulan terurut menurut keberangkatan pairing, ditambah violations dari roster terkini"
              + " dengan semua usulan dipasang. Pelanggaran sebuah usulan memuat id usulan itu di"
              + " assignmentIds.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  SuggestionsResponse suggestions(@PathVariable UUID id) {
    return service.suggestions(id);
  }

  @PostMapping("/solver-runs/{id}/accept")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Menerima usulan solver",
      description =
          "Hanya dari SUCCEEDED dan periode DRAFT. Tiap usulan divalidasi ulang terhadap roster"
              + " terkini; yang lolos disimpan sebagai penugasan SOLVER, yang gagal masuk rejected[]"
              + " dengan code SLOT_TAKEN, CREW_TAKEN, PAIRING_CANCELLED, atau RULE_ERROR. Run"
              + " dengan lockExisting=false lebih dulu menghapus penugasan SOLVER lama periode itu."
              + " Aman diulang.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.STATE_TRANSITION_INVALID
  })
  AcceptResponse accept(@PathVariable UUID id, @Valid @RequestBody AcceptRequest request) {
    return service.accept(id, request);
  }

  @PostMapping("/solver-runs/{id}/cancel")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Membatalkan solver run",
      description =
          "Dari QUEUED atau RUNNING menjadi CANCELLED. Worker menghentikan pencarian pada"
              + " heartbeat berikutnya; hasilnya tidak disimpan.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID
  })
  ResponseEntity<SolverRunResponse> cancel(@PathVariable UUID id) {
    return ETags.ok(service.cancel(id));
  }
}
