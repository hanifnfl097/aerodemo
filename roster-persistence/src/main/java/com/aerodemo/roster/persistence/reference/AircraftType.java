package com.aerodemo.roster.persistence.reference;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.Position;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Aircraft type with its crew complement (PRD 7.1). */
@Entity
@Table(name = "aircraft_types")
public class AircraftType extends VersionedEntity {

  @Column(name = "code", nullable = false, length = 10)
  private String code;

  @Column(name = "name", nullable = false, length = 80)
  private String name;

  @OneToMany(mappedBy = "aircraftType", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("position")
  private List<AircraftTypeComplement> complements = new ArrayList<>();

  protected AircraftType() {}

  public AircraftType(String code, String name) {
    update(code, name);
  }

  public final void update(String code, String name) {
    this.code = code;
    this.name = name;
  }

  /**
   * Replaces the whole complement. Existing rows are updated in place so the unique constraint on
   * (aircraft_type_id, position) never sees a delete-then-insert of the same position.
   */
  public void replaceComplements(Map<Position, Integer> requiredByPosition) {
    complements.removeIf(c -> !requiredByPosition.containsKey(c.getPosition()));
    requiredByPosition.forEach(
        (position, count) ->
            complements.stream()
                .filter(c -> c.getPosition() == position)
                .findFirst()
                .ifPresentOrElse(
                    c -> c.setRequiredCount(count),
                    () -> complements.add(new AircraftTypeComplement(this, position, count))));
  }

  /** Required count per position, in position order. */
  public Map<Position, Integer> complementByPosition() {
    Map<Position, Integer> result = new EnumMap<>(Position.class);
    complements.forEach(c -> result.put(c.getPosition(), c.getRequiredCount()));
    return result;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public List<AircraftTypeComplement> getComplements() {
    return Collections.unmodifiableList(complements);
  }
}
