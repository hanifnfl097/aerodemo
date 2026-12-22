package com.aerodemo.roster.api.notification;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.paging.PageResponse.PageInfo;
import com.aerodemo.roster.api.notification.NotificationDtos.NotificationResponse;
import com.aerodemo.roster.persistence.crew.CrewCredential;
import com.aerodemo.roster.persistence.notification.NotificationStore;
import com.aerodemo.roster.persistence.notification.NotificationStore.NewNotification;
import com.aerodemo.roster.persistence.notification.NotificationType;
import com.aerodemo.roster.persistence.request.LeaveRequest;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.persistence.user.UserRole;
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

  /** LEAVE_DECIDED to the requesting crew member (PRD 18.2, no dedup key). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void leaveDecided(LeaveRequest leave) {
    users
        .findByCrewMemberId(leave.getCrewMemberId())
        .ifPresent(
            user -> {
              Map<String, Object> attributes = new LinkedHashMap<>();
              attributes.put(
                  "type", messages.text("absenceType." + leave.getType().name(), Map.of()));
              attributes.put("startDate", leave.getStartDate());
              attributes.put("endDate", leave.getEndDate());
              attributes.put(
                  "note", leave.getDecisionNote() == null ? "" : leave.getDecisionNote());
              Map<String, Object> payload = new LinkedHashMap<>();
              payload.put("leaveRequestId", leave.getId());
              payload.put("status", leave.getStatus().name());
              store.insertAll(
                  List.of(
                      new NewNotification(
                          user.getId(),
                          NotificationType.LEAVE_DECIDED,
                          messages.text("notification.LEAVE_DECIDED.title", attributes),
                          messages.text(
                              "notification.LEAVE_DECIDED." + leave.getStatus().name() + ".body",
                              attributes),
                          json(payload),
                          null)));
            });
  }

  /**
   * CREDENTIAL_EXPIRING for one credential and threshold (PRD 18.2): to the crew member's account
   * and to every admin, deduplicated per credential, end date, threshold and user. The crew member
   * reads about "your" credential; admins see the employee number, never the name.
   *
   * @param threshold 30, 14, 7 or 0 (already ended)
   * @return notifications written, 0 when all of them already existed
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int credentialExpiring(
      CrewCredential credential, String employeeNo, int threshold, List<UserAccount> admins) {
    Map<String, Object> attributes = new LinkedHashMap<>();
    attributes.put(
        "type", messages.text("credentialType." + credential.getType().name(), Map.of()));
    attributes.put("employeeNo", employeeNo);
    attributes.put("validUntil", credential.getValidUntil());
    String variant = threshold == 0 ? "EXPIRED" : "EXPIRING";
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("credentialId", credential.getId());
    payload.put("crewMemberId", credential.getCrewMemberId());
    payload.put("validUntil", credential.getValidUntil());
    payload.put("threshold", threshold);
    String json = json(payload);
    String keyPrefix =
        "CRED:" + credential.getId() + ":" + credential.getValidUntil() + ":" + threshold + ":";

    List<NewNotification> notifications = new ArrayList<>();
    users
        .findByCrewMemberId(credential.getCrewMemberId())
        .ifPresent(
            user ->
                notifications.add(
                    new NewNotification(
                        user.getId(),
                        NotificationType.CREDENTIAL_EXPIRING,
                        messages.text("notification.CREDENTIAL_EXPIRING.CREW.title", attributes),
                        messages.text(
                            "notification.CREDENTIAL_EXPIRING.CREW." + variant + ".body",
                            attributes),
                        json,
                        keyPrefix + user.getId())));
    for (UserAccount admin : admins) {
      notifications.add(
          new NewNotification(
              admin.getId(),
              NotificationType.CREDENTIAL_EXPIRING,
              messages.text("notification.CREDENTIAL_EXPIRING.ADMIN.title", attributes),
              messages.text(
                  "notification.CREDENTIAL_EXPIRING.ADMIN." + variant + ".body", attributes),
              json,
              keyPrefix + admin.getId()));
    }
    return store.insertAll(notifications);
  }

  /** SWAP_REQUESTED to the target crew member when a swap is created (PRD 18.2). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void swapRequestedToTarget(
      UUID targetCrewMemberId, RosterPairing pairing, Position position, UUID swapId) {
    List<UserAccount> recipients =
        users.findByCrewMemberId(targetCrewMemberId).map(List::of).orElse(List.of());
    swapNotifications(
        NotificationType.SWAP_REQUESTED,
        "notification.SWAP_REQUESTED.title",
        "notification.SWAP_REQUESTED.TARGET.body",
        recipients,
        pairing,
        position,
        swapId,
        null);
  }

  /** SWAP_REQUESTED to every enabled scheduler once the target accepts (PRD 18.2). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void swapRequestedToSchedulers(RosterPairing pairing, Position position, UUID swapId) {
    swapNotifications(
        NotificationType.SWAP_REQUESTED,
        "notification.SWAP_REQUESTED.title",
        "notification.SWAP_REQUESTED.SCHEDULER.body",
        users.findByRoleAndEnabledTrueOrderByUsername(UserRole.SCHEDULER),
        pairing,
        position,
        swapId,
        null);
  }

  /**
   * SWAP_DECIDED to the requester and the target (PRD 18.2). {@code outcome} is APPROVED, REJECTED,
   * DECLINED, CANCELLED or EXPIRED and picks the text.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void swapDecided(
      String outcome,
      Collection<UUID> crewMemberIds,
      RosterPairing pairing,
      Position position,
      UUID swapId) {
    swapNotifications(
        NotificationType.SWAP_DECIDED,
        "notification.SWAP_DECIDED.title",
        "notification.SWAP_DECIDED." + outcome + ".body",
        users.findByCrewMemberIdIn(crewMemberIds),
        pairing,
        position,
        swapId,
        outcome);
  }

  private void swapNotifications(
      NotificationType type,
      String titleKey,
      String bodyKey,
      List<UserAccount> recipients,
      RosterPairing pairing,
      Position position,
      UUID swapId,
      String outcome) {
    if (recipients.isEmpty()) {
      return;
    }
    Map<String, Object> attributes =
        Map.of(
            "pairing", pairing.getCode(),
            "position", messages.text("position." + position.name(), Map.of()),
            "date", pairing.getSpanStart().atZone(settings.zone()).toLocalDate());
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("swapRequestId", swapId);
    payload.put("pairingId", pairing.getId());
    if (outcome != null) {
      payload.put("outcome", outcome);
    }
    String title = messages.text(titleKey, attributes);
    String body = messages.text(bodyKey, attributes);
    store.insertAll(
        recipients.stream()
            .map(user -> new NewNotification(user.getId(), type, title, body, json(payload), null))
            .toList());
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
