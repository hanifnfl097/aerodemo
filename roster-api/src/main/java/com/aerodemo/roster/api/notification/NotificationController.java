package com.aerodemo.roster.api.notification;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.notification.NotificationDtos.NotificationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
@Tag(name = "notifications")
class NotificationController {

  private final NotificationService service;

  NotificationController(NotificationService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Notifikasi milik pengguna yang login",
      description = "Terbaru dulu. unread=true hanya yang belum dibaca. Tidak mendukung sort.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<NotificationResponse> list(
      @RequestParam(defaultValue = "false") boolean unread,
      @ParameterObject @Valid PageQuery page) {
    return service.list(unread, page);
  }

  @PostMapping("/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Menandai satu notifikasi dibaca",
      description = "Aman diulang. Notifikasi milik pengguna lain dijawab NOT_FOUND.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  void read(@PathVariable UUID id) {
    service.markRead(id);
  }

  @PostMapping("/read-all")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Menandai semua notifikasi dibaca",
      description = "Semua notifikasi milik pengguna yang login. Idempoten. 204.")
  void readAll() {
    service.markAllRead();
  }
}
