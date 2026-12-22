package com.aerodemo.roster.api.demo;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.persistence.demo.DemoDataProperties;
import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** PRD 13.12: the nightly reset of the public demo. */
@RestController
@RequestMapping("/admin/demo-data")
@Tag(name = "ops")
class DemoDataController {

  private static final Logger log = LoggerFactory.getLogger(DemoDataController.class);

  private final ObjectProvider<DemoDataSeeder> seeder;
  private final DemoDataProperties properties;

  DemoDataController(ObjectProvider<DemoDataSeeder> seeder, DemoDataProperties properties) {
    this.seeder = seeder;
    this.properties = properties;
  }

  @PostMapping("/reset")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Reset data demo",
      description =
          "Hanya aktif pada profil demo (selain itu 404): mengosongkan semua data lalu memuat"
              + " ulang seed bagian 19 dalam satu transaksi. Semua sesi berakhir karena akun"
              + " dibuat ulang; login lagi dengan kata sandi demo.")
  @ApiResponse(responseCode = "204", description = "Data demo dimuat ulang")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND})
  ResponseEntity<Void> reset() {
    DemoDataSeeder demo = seeder.getIfAvailable();
    if (!properties.resetEnabled() || demo == null) {
      throw ApiException.notFound();
    }
    log.warn("Demo data reset requested");
    demo.reset();
    return ResponseEntity.noContent().build();
  }
}
