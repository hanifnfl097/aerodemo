package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.reference.ReferenceDtos.AirportRequest;
import com.aerodemo.roster.api.reference.ReferenceDtos.AirportResponse;
import com.aerodemo.roster.persistence.reference.Airport;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AirportService {

  static final Map<String, String> SORTS =
      Map.of("iataCode", "iataCode", "name", "name", "city", "city");

  private final AirportRepository airports;
  private final ReferenceMapper mapper;
  private final AuditService audit;

  public AirportService(AirportRepository airports, ReferenceMapper mapper, AuditService audit) {
    this.airports = airports;
    this.mapper = mapper;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public PageResponse<AirportResponse> list(String q, PageQuery page) {
    String term = q == null ? "" : q.trim();
    return PageResponse.of(
        airports.search(term, page.toPageable(SORTS, Sort.by("iataCode"))), mapper::toResponse);
  }

  @Transactional(readOnly = true)
  public AirportResponse get(UUID id) {
    return mapper.toResponse(find(id));
  }

  @Transactional
  public AirportResponse create(AirportRequest request) {
    String iata = upper(request.iataCode());
    validateZone(request.timezone());
    if (airports.findByIataCode(iata).isPresent()) {
      throw ApiException.duplicate();
    }
    Airport airport =
        new Airport(
            iata,
            upper(request.icaoCode()),
            request.name().trim(),
            request.city().trim(),
            request.timezone());
    AirportResponse created = mapper.toResponse(airports.saveAndFlush(airport));
    audit.record(AuditAction.AIRPORT_CREATED, created.id(), null, null, created);
    return created;
  }

  @Transactional
  public AirportResponse update(UUID id, long expectedVersion, AirportRequest request) {
    validateZone(request.timezone());
    Airport airport = find(id);
    ETags.check(expectedVersion, airport.getVersion());
    AirportResponse before = mapper.toResponse(airport);
    airport.update(
        upper(request.iataCode()),
        upper(request.icaoCode()),
        request.name().trim(),
        request.city().trim(),
        request.timezone());
    AirportResponse after = mapper.toResponse(airports.saveAndFlush(airport));
    audit.record(AuditAction.AIRPORT_UPDATED, id, null, before, after);
    return after;
  }

  /** PRD 7.1: a region id from the IANA database, not an offset such as +07:00. */
  private static void validateZone(String timezone) {
    if (!ZoneId.getAvailableZoneIds().contains(timezone)) {
      throw ApiException.invalid("timezone", "timezoneInvalid");
    }
  }

  private static String upper(String code) {
    return code == null ? null : code.toUpperCase(Locale.ROOT);
  }

  private Airport find(UUID id) {
    return airports.findById(id).orElseThrow(ApiException::notFound);
  }
}
