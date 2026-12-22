package com.aerodemo.roster.api.notification;

import com.aerodemo.roster.persistence.notification.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Bodies of the {@code notifications} endpoints (PRD 13.11). */
public final class NotificationDtos {

  private NotificationDtos() {}

  @Schema(name = "NotificationResponse")
  public record NotificationResponse(
      UUID id,
      @Schema(example = "ROSTER_PUBLISHED") NotificationType type,
      @Schema(example = "Roster 2027-01 sudah terbit") String title,
      String body,
      @Schema(
              nullable = true,
              description = "Id terkait, misalnya periodId, pairingId, assignmentId")
          JsonNode payload,
      @Schema(nullable = true) Instant readAt,
      Instant createdAt) {}
}
