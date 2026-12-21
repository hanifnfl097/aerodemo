package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.rules.Violation;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Turns violations into their JSON form. The rules module knows the crew member's id and employee
 * number only; the full name for the {@code crew} object of PRD 11 is read here in one query.
 */
@Component
public class ViolationViews {

  private final CrewMemberRepository crewMembers;

  ViolationViews(CrewMemberRepository crewMembers) {
    this.crewMembers = crewMembers;
  }

  public List<ViolationResponse> of(List<Violation> violations) {
    if (violations.isEmpty()) {
      return List.of();
    }
    List<UUID> ids =
        violations.stream().map(Violation::crewId).filter(Objects::nonNull).distinct().toList();
    Map<UUID, String> names =
        ids.isEmpty()
            ? Map.of()
            : crewMembers.findAllById(ids).stream()
                .collect(Collectors.toMap(CrewMember::getId, CrewMember::getFullName));
    return violations.stream()
        .map(v -> ViolationResponse.of(v, v.crewId() == null ? null : names.get(v.crewId())))
        .toList();
  }

  public ViolationResponse of(Violation violation) {
    return of(List.of(violation)).getFirst();
  }
}
