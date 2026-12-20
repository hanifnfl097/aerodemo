package com.aerodemo.roster.persistence.reference;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Airport (PRD 7.1). IATA/ICAO codes are fixed-width char columns. */
@Entity
@Table(name = "airports")
public class Airport extends VersionedEntity {

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "iata_code", nullable = false, length = 3)
  private String iataCode;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "icao_code", length = 4)
  private String icaoCode;

  @Column(name = "name", nullable = false, length = 120)
  private String name;

  @Column(name = "city", nullable = false, length = 80)
  private String city;

  @Column(name = "timezone", nullable = false, length = 64)
  private String timezone;

  protected Airport() {}

  public Airport(String iataCode, String icaoCode, String name, String city, String timezone) {
    update(iataCode, icaoCode, name, city, timezone);
  }

  public final void update(
      String iataCode, String icaoCode, String name, String city, String timezone) {
    this.iataCode = iataCode;
    this.icaoCode = icaoCode;
    this.name = name;
    this.city = city;
    this.timezone = timezone;
  }

  public String getIataCode() {
    return iataCode;
  }

  public String getIcaoCode() {
    return icaoCode;
  }

  public String getName() {
    return name;
  }

  public String getCity() {
    return city;
  }

  public String getTimezone() {
    return timezone;
  }
}
