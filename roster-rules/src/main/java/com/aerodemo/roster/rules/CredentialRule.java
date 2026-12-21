package com.aerodemo.roster.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * R10: for each assignment and each credential type its group requires, one credential must be
 * valid from the first leg's date to the last leg's date (calendar zone). One that ends within
 * {@code warning-days} days after the last leg gives a warning.
 */
public final class CredentialRule implements Rule {

  @Override
  public String id() {
    return "R10";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig.Credentials config = input.config().credentials();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      for (CrewSchedule.Item item : schedule.items()) {
        Pairing pairing = item.pairing();
        LocalDate firstDate = pairing.spanStart().atZone(input.zone()).toLocalDate();
        LocalDate lastDate = pairing.spanEnd().atZone(input.zone()).toLocalDate();
        for (CredentialType type : config.requiredFor(crew.roleGroup())) {
          Optional<Credential> valid =
              crew.credentials().stream()
                  .filter(c -> c.type() == type)
                  .filter(
                      c -> !c.validFrom().isAfter(firstDate) && !c.validUntil().isBefore(lastDate))
                  .max(Comparator.comparing(Credential::validUntil));
          ViolationBuilder builder;
          if (valid.isEmpty()) {
            String until =
                crew.credentials().stream()
                    .filter(c -> c.type() == type)
                    .map(Credential::validUntil)
                    .max(LocalDate::compareTo)
                    .map(Fmt::date)
                    .orElse("tidak ada");
            builder =
                ViolationBuilder.of("CREDENTIAL_EXPIRED", Severity.ERROR, id())
                    .param("validUntil", until)
                    .param("pairingEnd", Fmt.date(lastDate));
          } else {
            long days = ChronoUnit.DAYS.between(lastDate, valid.get().validUntil());
            if (days > config.warningDays()) {
              continue;
            }
            builder =
                ViolationBuilder.of("CREDENTIAL_EXPIRING_SOON", Severity.WARNING, id())
                    .numbers(days, config.warningDays(), "DAYS")
                    .param("validUntil", Fmt.date(valid.get().validUntil()))
                    .param("days", String.valueOf(days));
          }
          violations.add(
              builder
                  .crew(crew)
                  .item(item)
                  .window(pairing.spanStart(), pairing.spanEnd())
                  .param("credential", Fmt.credential(type))
                  .param("pairing", pairing.code())
                  .build());
        }
      }
    }
    return violations;
  }
}
