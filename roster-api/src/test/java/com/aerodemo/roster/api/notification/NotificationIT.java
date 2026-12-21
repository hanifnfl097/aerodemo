package com.aerodemo.roster.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** PRD 13.11: each user reads and marks only their own notifications. */
class NotificationIT extends AbstractApiIT {

  private UUID first;
  private UUID second;

  @BeforeEach
  void threeNotifications() {
    first = insert(CREW, "Satu", "2027-01-05T01:00:00Z");
    second = insert(CREW, "Dua", "2027-01-05T02:00:00Z");
    insert("ad-1004", "Milik kru lain", "2027-01-05T02:30:00Z");
  }

  private UUID insert(String username, String title, String createdAt) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into notifications (id, user_id, type, title, body, payload, created_at)"
            + " values (?, ?, 'ASSIGNMENT_CHANGED', ?, 'Isi', '{\"pairingId\": \"x\"}'::jsonb,"
            + " ?::timestamptz)",
        id,
        userId(username),
        title,
        createdAt);
    return id;
  }

  @Test
  void listsOwnNotificationsNewestFirstWithPaging() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(2))
        .andExpect(jsonPath("$.content[0].id").value(second.toString()))
        .andExpect(jsonPath("$.content[0].type").value("ASSIGNMENT_CHANGED"))
        .andExpect(jsonPath("$.content[0].payload.pairingId").value("x"))
        .andExpect(jsonPath("$.content[0].readAt").doesNotExist())
        .andExpect(jsonPath("$.content[1].id").value(first.toString()))
        .andExpect(jsonPath("$.page.totalElements").value(2));
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications?size=1&page=1")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(first.toString()))
        .andExpect(jsonPath("$.page.totalPages").value(2));
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications?sort=title,asc")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(ADMIN, get("/api/v1/notifications")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(0));
  }

  @Test
  void marksOneOrAllAsRead() throws Exception {
    mockMvc
        .perform(as(CREW, post("/api/v1/notifications/" + first + "/read")))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(CREW, post("/api/v1/notifications/" + first + "/read")))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications?unread=true")))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(second.toString()));
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications")))
        .andExpect(jsonPath("$.content[1].readAt").value(clock.instant().toString()));

    mockMvc
        .perform(as(CREW, post("/api/v1/notifications/read-all")))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(CREW, get("/api/v1/notifications?unread=true")))
        .andExpect(jsonPath("$.content.length()").value(0));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from notifications where read_at is null", Integer.class))
        .as("the other crew member's notification stays unread")
        .isEqualTo(1);
  }

  @Test
  void someoneElsesNotificationIsNotFound() throws Exception {
    UUID foreign =
        jdbc.queryForObject(
            "select id from notifications where user_id = ?", UUID.class, userId("ad-1004"));
    for (UUID id : List.of(foreign, UUID.randomUUID())) {
      mockMvc
          .perform(as(CREW, post("/api/v1/notifications/" + id + "/read")))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    mockMvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());
  }
}
