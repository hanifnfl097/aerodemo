package com.aerodemo.roster.api.notification;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.paging.PageResponse.PageInfo;
import com.aerodemo.roster.api.notification.NotificationDtos.NotificationResponse;
import com.aerodemo.roster.persistence.notification.NotificationStore;
import com.aerodemo.roster.persistence.notification.NotificationStore.NewNotification;
import com.aerodemo.roster.persistence.notification.NotificationType;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.rules.Position;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Notifications of PRD 13.11 and 18.2. They are created in the transaction of the change that
 * triggers them, so a rolled-back change leaves no notification. Texts come from {@code
 * messages_id.properties} and name only the recipient's own data.
 */
@Service
public class NotificationService {

  /** What happened to the recipient's assignment. */
  public enum Change {
    ADDED,
    REMOVED
  }

  private final NotificationStore store;
  private final UserAccountRepository users;
  private final ApiMessages messages;
  private final RuleSettings settings;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  NotificationService(
      NotificationStore store,
      UserAccountRepository users,
      ApiMessages messages,
      RuleSettings settings,
      JsonMapper jsonMapper,
      Clock clock) {
    this.store = store;
    this.users = users;
    this.messages = messages;
    this.settings = settings;
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  /**
   * ROSTER_PUBLISHED to the account of every crew member given (PRD 18.2), deduplicated per period,
   * publication and user.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int rosterPublished(RosterPeriod period, Collection<UUID> crewMemberIds) {
    if (crewMemberIds.isEmpty()) {
      return 0;
    }
    Map<String, Object> attributes =
        Map.of(
            "period", period.getName(),
            "startDate", period.getStartDate(),
            "endDate", period.getEndDate());
    String title = messages.text("notification.ROSTER_PUBLISHED.title", attributes);
    String body = messages.text("notification.ROSTER_PUBLISHED.body", attributes);
    String payload = json(Map.of("periodId", period.getId()));
    long epoch = period.getPublishedAt().getEpochSecond();
    List<NewNotification> notifications = new ArrayList<>();
    for (UserAccount user : users.findByCrewMemberIdIn(crewMemberIds)) {
      notifications.add(
          new NewNotification(
              user.getId(),
              NotificationType.ROSTER_PUBLISHED,
              title,
              body,
              payload,
              "PUB:" + period.getId() + ":" + epoch + ":" + user.getId()));
    }
    return store.insertAll(notifications);
  }

  /** ASSIGNMENT_CHANGED to one crew member, when it has an account (PRD 18.2, no dedup key). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void assignmentChanged(
      Change change,
      UUID crewMemberId,
      RosterPairing pairing,
      Position position,
      UUID assignmentId,
      String reason) {
    users
        .findByCrewMemberId(crewMemberId)
        .ifPresent(
            user -> {
              Map<String, Object> attributes =
                  Map.of(
                      "pairing", pairing.getCode(),
                      "position", messages.text("position." + position.name(), Map.of()),
                      "date", pairing.getSpanStart().atZone(settings.zone()).toLocalDate(),
                      "reason", reason);
              Map<String, Object> payload = new LinkedHashMap<>();
              payload.put("change", change.name());
              payload.put("pairingId", pairing.getId());
              payload.put("periodId", pairing.getRosterPeriodId());
              payload.put("assignmentId", assignmentId);
              store.insertAll(
                  List.of(
                      new NewNotification(
                          user.getId(),
                          NotificationType.ASSIGNMENT_CHANGED,
                          messages.text("notification.ASSIGNMENT_CHANGED.title", attributes),
                          messages.text(
                              "notification.ASSIGNMENT_CHANGED." + change.name() + ".body",
                              attributes),
                          json(payload),
                          null)));
            });
  }

  /** The caller's notifications, newest first. */
  @Transactional(readOnly = true)
  public PageResponse<NotificationResponse> list(boolean unreadOnly, PageQuery page) {
    UUID userId = CurrentUser.get().id();
    Pageable pageable = page.toPageable(Map.of(), Sort.unsorted());
    long total = store.count(userId, unreadOnly);
    List<NotificationResponse> content =
        store.page(userId, unreadOnly, (int) pageable.getOffset(), pageable.getPageSize()).stream()
            .map(
                row ->
                    new NotificationResponse(
                        row.id(),
                        row.type(),
                        row.title(),
                        row.body(),
                        row.payload() == null ? null : jsonMapper.readTree(row.payload()),
                        row.readAt(),
                        row.createdAt()))
            .toList();
    int size = pageable.getPageSize();
    return new PageResponse<>(
        content,
        new PageInfo(pageable.getPageNumber(), size, total, (int) ((total + size - 1) / size)));
  }

  /** Idempotent; someone else's notification is NOT_FOUND. */
  @Transactional
  public void markRead(UUID id) {
    if (!store.markRead(id, CurrentUser.get().id(), Instant.now(clock))) {
      throw ApiException.notFound();
    }
  }

  @Transactional
  public void markAllRead() {
    store.markAllRead(CurrentUser.get().id(), Instant.now(clock));
  }

  private String json(Map<String, ?> value) {
    Map<String, Object> copy = new LinkedHashMap<>();
    value.forEach((k, v) -> copy.put(k, v == null ? null : Objects.toString(v)));
    return jsonMapper.writeValueAsString(copy);
  }
}
