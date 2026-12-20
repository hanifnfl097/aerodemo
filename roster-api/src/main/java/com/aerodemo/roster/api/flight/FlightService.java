package com.aerodemo.roster.api.flight;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.flight.FlightDtos.FlightRequest;
import com.aerodemo.roster.api.flight.FlightDtos.FlightResponse;
import com.aerodemo.roster.api.flight.FlightDtos.FlightUpdateRequest;
import com.aerodemo.roster.api.pairing.PairingService;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import com.aerodemo.roster.persistence.roster.Flight;
import com.aerodemo.roster.persistence.roster.FlightRepository;
import com.aerodemo.roster.persistence.roster.FlightStatus;
import com.aerodemo.roster.persistence.roster.PairingLeg;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Flights of a roster period (PRD 7.4, 13.4). Writes need a DRAFT period. */
@Service
public class FlightService {

  static final Map<String, String> SORTS =
      Map.of("schedDeparture", "schedDeparture", "flightNo", "flightNo");

  private final FlightRepository flights;
  private final RosterPeriodRepository periods;
  private final RosterPairingRepository pairings;
  private final AirportRepository airports;
  private final AircraftTypeRepository aircraftTypes;
  private final RosterLocks locks;
  private final PairingService pairingService;
  private final AuditService audit;
  private final RosterProperties properties;

  public FlightService(
      FlightRepository flights,
      RosterPeriodRepository periods,
      RosterPairingRepository pairings,
      AirportRepository airports,
      AircraftTypeRepository aircraftTypes,
      RosterLocks locks,
      PairingService pairingService,
      AuditService audit,
      RosterProperties properties) {
    this.flights = flights;
    this.periods = periods;
    this.pairings = pairings;
    this.airports = airports;
    this.aircraftTypes = aircraftTypes;
    this.locks = locks;
    this.pairingService = pairingService;
    this.audit = audit;
    this.properties = properties;
  }

  /** {@code from}/{@code to} filter on the scheduled departure, {@code [from, to)}. */
  @Transactional(readOnly = true)
  public PageResponse<FlightResponse> list(
      UUID periodId,
      Instant from,
      Instant to,
      FlightStatus status,
      Boolean unassigned,
      PageQuery page) {
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    Specification<Flight> spec = Specification.unrestricted();
    if (periodId != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("rosterPeriodId"), periodId));
    }
    if (from != null) {
      spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("schedDeparture"), from));
    }
    if (to != null) {
      spec = spec.and((root, q, cb) -> cb.lessThan(root.get("schedDeparture"), to));
    }
    if (status != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
    }
    if (unassigned != null) {
      spec =
          spec.and(
              (root, query, cb) -> {
                Subquery<UUID> inPairing = query.subquery(UUID.class);
                var leg = inPairing.from(PairingLeg.class);
                inPairing.select(leg.get("flightId"));
                var member = root.get("id").in(inPairing);
                return unassigned ? cb.not(member) : member;
              });
    }
    Page<Flight> result = flights.findAll(spec, page.toPageable(SORTS, Sort.by("schedDeparture")));
    Map<UUID, UUID> pairingByFlight =
        pairingIds(result.getContent().stream().map(Flight::getId).toList());
    return PageResponse.of(result, f -> FlightResponse.of(f, pairingByFlight.get(f.getId())));
  }

  @Transactional(readOnly = true)
  public FlightResponse get(UUID id) {
    Flight flight = find(id);
    return FlightResponse.of(flight, pairingIds(List.of(id)).get(id));
  }

  @Transactional
  public FlightResponse create(FlightRequest request) {
    if (!periods.existsById(request.periodId())) {
      throw ApiException.invalid("periodId", "periodNotFound");
    }
    RosterPeriod period = locks.lockPeriod(request.periodId());
    RosterLocks.requireDraft(period);
    FlightUpdateRequest body = request.withoutPeriod();
    validate(period, body);
    Flight saved =
        flights.saveAndFlush(
            new Flight(
                period.getId(),
                body.flightNo(),
                body.originId(),
                body.destinationId(),
                body.schedDeparture(),
                body.schedArrival(),
                body.aircraftTypeId(),
                Objects.requireNonNullElse(body.status(), FlightStatus.SCHEDULED)));
    FlightResponse response = FlightResponse.of(saved, null);
    audit.record(AuditAction.FLIGHT_CREATED, saved.getId(), period.getId(), null, response);
    return response;
  }

  /**
   * PRD 13.4: when the flight sits in a pairing, the pairing's span, the span copies of its
   * assignments and the rules follow in the same transaction.
   */
  @Transactional
  public FlightResponse update(UUID id, long expectedVersion, FlightUpdateRequest request) {
    Flight flight = find(id);
    RosterPeriod period = locks.lockPeriod(flight.getRosterPeriodId());
    RosterLocks.requireDraft(period);
    ETags.check(expectedVersion, flight.getVersion());
    validate(period, request);
    UUID pairingId = pairingIds(List.of(id)).get(id);
    FlightResponse before = FlightResponse.of(flight, pairingId);
    flight.update(
        request.flightNo(),
        request.originId(),
        request.destinationId(),
        request.schedDeparture(),
        request.schedArrival(),
        request.aircraftTypeId(),
        Objects.requireNonNullElse(request.status(), flight.getStatus()));
    Flight saved = flights.saveAndFlush(flight);
    pairingService.refreshAfterFlightChange(id);
    FlightResponse after = FlightResponse.of(saved, pairingId);
    audit.record(AuditAction.FLIGHT_UPDATED, id, period.getId(), before, after);
    return after;
  }

  @Transactional
  public void delete(UUID id, long expectedVersion) {
    Flight flight = find(id);
    RosterPeriod period = locks.lockPeriod(flight.getRosterPeriodId());
    RosterLocks.requireDraft(period);
    ETags.check(expectedVersion, flight.getVersion());
    if (pairings.isFlightInAnyPairing(id)) {
      throw ApiException.invalid("id", "flightInPairing");
    }
    audit.record(
        AuditAction.FLIGHT_DELETED, id, period.getId(), FlightResponse.of(flight, null), null);
    flights.delete(flight);
    flights.flush();
  }

  /**
   * Route and times (PRD 7.4); both times fall on dates of the period in roster.calendar-zone. A
   * second flight with the same number and departure is rejected by the database (DUPLICATE).
   */
  private void validate(RosterPeriod period, FlightUpdateRequest request) {
    if (request.originId().equals(request.destinationId())) {
      throw ApiException.invalid("destinationId", "sameOriginAndDestination");
    }
    if (!request.schedArrival().isAfter(request.schedDeparture())) {
      throw ApiException.invalid("schedArrival", "arrivalNotAfterDeparture");
    }
    if (!period.contains(localDate(request.schedDeparture()))) {
      throw ApiException.invalid("schedDeparture", "dateOutsidePeriod");
    }
    if (!period.contains(localDate(request.schedArrival()))) {
      throw ApiException.invalid("schedArrival", "dateOutsidePeriod");
    }
    if (!airports.existsById(request.originId())) {
      throw ApiException.invalid("originId", "airportNotFound");
    }
    if (!airports.existsById(request.destinationId())) {
      throw ApiException.invalid("destinationId", "airportNotFound");
    }
    if (!aircraftTypes.existsById(request.aircraftTypeId())) {
      throw ApiException.invalid("aircraftTypeId", "aircraftTypeNotFound");
    }
  }

  private LocalDate localDate(Instant instant) {
    return LocalDate.ofInstant(instant, properties.calendarZone());
  }

  private Map<UUID, UUID> pairingIds(Collection<UUID> flightIds) {
    if (flightIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, UUID> result = new HashMap<>();
    for (Object[] row : pairings.findPairingIdsByFlightIds(flightIds)) {
      result.put((UUID) row[0], (UUID) row[1]);
    }
    return result;
  }

  private Flight find(UUID id) {
    return flights.findById(id).orElseThrow(ApiException::notFound);
  }
}
