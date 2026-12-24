package com.aerodemo.roster.api.swap;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.swap.SwapDtos.SwapOptionsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Choices for a swap request from the crew member's own schedule (v1.1.0, ADR 0002). */
@RestController
@RequestMapping("/me")
@Tag(name = "swaps")
class SwapOptionsController {

  private final SwapService service;

  SwapOptionsController(SwapService service) {
    this.service = service;
  }

  @GetMapping("/swap-options")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Pilihan tukar jadwal untuk satu penugasan sendiri",
      description =
          "Rekan aktif berposisi sama beserta penugasan mereka di periode yang sama yang berangkat"
              + " paling cepat roster.swap.min-notice lagi. Hanya penugasan sendiri (lainnya 404)"
              + " pada periode PUBLISHED (selainnya 409 PERIOD_NOT_EDITABLE). Tidak menjalankan"
              + " aturan; POST /swap-requests yang memutuskan.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  SwapOptionsResponse options(@RequestParam UUID assignmentId) {
    return service.options(assignmentId);
  }
}
