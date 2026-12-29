package com.aerodemo.roster.api.audit;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.persistence.audit.AuditEventStore;
import com.aerodemo.roster.persistence.audit.AuditEventStore.AuditEventRow;
import com.aerodemo.roster.persistence.audit.AuditEventStore.Filter;
import com.aerodemo.roster.persistence.user.UserRole;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read-only audit trail (PRD 13.7, 15.2). There is no write endpoint. */
@RestController
@RequestMapping("/audit-events")
@Tag(name = "audit")
class AuditController {

  private final AuditEventStore store;
  private final JsonMapper jsonMapper;

  AuditController(AuditEventStore store, JsonMapper jsonMapper) {
    this.store = store;
    this.jsonMapper = jsonMapper;
  }

  @Schema(name = "AuditEvent")
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record AuditEventResponse(
      UUID id,
      Instant occurredAt,
      UUID actorUserId,
      @Schema(example = "scheduler1") String actorUsername,
      @Schema(
              example = "SCHEDULER",
              description =
                  "Peran pelaku saat aksi dicatat (sejak v1.5.0). Tidak ada untuk proses sistem"
                      + " dan untuk kejadian yang dicatat sebelum v1.5.0.")
          UserRole actorRole,
      @Schema(example = "ASSIGNMENT_CREATED") String action,
      @Schema(example = "ASSIGNMENT") String entityType,
      UUID entityId,
      UUID rosterPeriodId,
      @Schema(description = "Hanya pada detail") JsonNode before,
      @Schema(description = "Hanya pada detail") JsonNode after,
      String requestId) {}

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Daftar kejadian audit",
      description =
          "Urutan: sort=occurredAt,desc (bawaan, terbaru dulu) atau occurredAt,asc (sejak"
              + " v1.2.0); kolom lain 400. since eksklusif, from/to = [from, to)."
              + " before/after hanya ada di detail.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  @Transactional(readOnly = true)
  public PageResponse<AuditEventResponse> list(
      @RequestParam(required = false) UUID periodId,
      @RequestParam(required = false) AuditAction.EntityType entityType,
      @RequestParam(required = false) UUID entityId,
      @Parameter(description = "Username pelaku") @RequestParam(required = false) String actor,
      @Parameter(description = "Peran pelaku saat aksi dicatat (sejak v1.5.0)")
          @RequestParam(required = false)
          UserRole actorRole,
      @RequestParam(required = false) AuditAction action,
      @Parameter(description = "Hanya kejadian setelah instan ini") @RequestParam(required = false)
          Instant since,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @ParameterObject @Valid PageQuery page) {
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    Pageable pageable =
        page.toPageable(
            Map.of("occurredAt", "occurredAt"), Sort.by(Sort.Direction.DESC, "occurredAt"));
    Sort.Order order = pageable.getSort().getOrderFor("occurredAt");
    Filter filter =
        new Filter(
            periodId,
            entityType == null ? null : entityType.name(),
            entityId,
            actor,
            actorRole == null ? null : actorRole.name(),
            action == null ? null : action.name(),
            since,
            from,
            to);
    return PageResponse.of(
        store.search(
            filter,
            pageable.getPageNumber(),
            pageable.getPageSize(),
            order == null ? Sort.Direction.DESC : order.getDirection()),
        row -> toResponse(row, false));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Detail kejadian audit beserta before dan after",
      description = "Satu kejadian lengkap dengan before dan after (PRD 13.7).")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  public AuditEventResponse get(@PathVariable UUID id) {
    return store.findById(id).map(row -> toResponse(row, true)).orElseThrow(ApiException::notFound);
  }

  private AuditEventResponse toResponse(AuditEventRow row, boolean withDocuments) {
    return new AuditEventResponse(
        row.id(),
        row.occurredAt(),
        row.actorUserId(),
        row.actorUsername(),
        row.actorRole() == null ? null : UserRole.valueOf(row.actorRole()),
        row.action(),
        row.entityType(),
        row.entityId(),
        row.rosterPeriodId(),
        withDocuments ? parse(row.beforeJson()) : null,
        withDocuments ? parse(row.afterJson()) : null,
        row.requestId());
  }

  private JsonNode parse(String json) {
    return json == null ? null : jsonMapper.readTree(json);
  }
}
