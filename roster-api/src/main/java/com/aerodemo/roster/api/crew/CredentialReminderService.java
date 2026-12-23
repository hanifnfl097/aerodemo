package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.notification.NotificationService;
import com.aerodemo.roster.persistence.crew.CrewCredential;
import com.aerodemo.roster.persistence.crew.CrewCredentialRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.persistence.user.UserRole;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Job {@code credential-reminders} (PRD 18.2, 18.3): CREDENTIAL_EXPIRING once per credential,
 * threshold and recipient. Only the latest credential of a type counts, so renewing one stops the
 * reminders of the old one. When several thresholds have passed since the last run, only the
 * nearest one is sent (ADR 0002).
 */
@Service
public class CredentialReminderService {

  private final CrewCredentialRepository credentials;
  private final CrewMemberRepository crewMembers;
  private final UserAccountRepository users;
  private final NotificationService notifications;
  private final RuleSettings settings;
  private final Clock clock;

  CredentialReminderService(
      CrewCredentialRepository credentials,
      CrewMemberRepository crewMembers,
      UserAccountRepository users,
      NotificationService notifications,
      RuleSettings settings,
      Clock clock) {
    this.credentials = credentials;
    this.crewMembers = crewMembers;
    this.users = users;
    this.notifications = notifications;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Sends the reminders due today in the calendar zone.
   *
   * @param thresholds days before the end date, e.g. 30, 14, 7; 0 stands for "already ended"
   * @return notifications written in this run
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int sendDue(List<Integer> thresholds) {
    LocalDate today = clock.instant().atZone(settings.zone()).toLocalDate();
    int widest = Collections.max(thresholds);
    List<CrewCredential> due = credentials.findLatestEndingOnOrBefore(today.plusDays(widest));
    if (due.isEmpty()) {
      return 0;
    }
    Map<UUID, CrewMember> crewById =
        crewMembers
            .findAllById(due.stream().map(CrewCredential::getCrewMemberId).distinct().toList())
            .stream()
            .collect(Collectors.toMap(CrewMember::getId, Function.identity()));
    List<UserAccount> admins = users.findByRoleAndEnabledTrueOrderByUsername(UserRole.ADMIN);
    int written = 0;
    for (CrewCredential credential : due) {
      long daysLeft = ChronoUnit.DAYS.between(today, credential.getValidUntil());
      OptionalInt threshold = thresholdFor(daysLeft, thresholds);
      if (threshold.isPresent()) {
        written +=
            notifications.credentialExpiring(
                credential,
                crewById.get(credential.getCrewMemberId()).getEmployeeNo(),
                threshold.getAsInt(),
                admins);
      }
    }
    return written;
  }

  /**
   * The threshold a credential with {@code daysLeft} days of validity has reached: 0 once it has
   * ended (end date before today), else the smallest positive threshold not below {@code daysLeft}.
   */
  static OptionalInt thresholdFor(long daysLeft, List<Integer> thresholds) {
    if (daysLeft < 0) {
      return thresholds.contains(0) ? OptionalInt.of(0) : OptionalInt.empty();
    }
    return thresholds.stream()
        .mapToInt(Integer::intValue)
        .filter(t -> t > 0 && daysLeft <= t)
        .min();
  }
}
