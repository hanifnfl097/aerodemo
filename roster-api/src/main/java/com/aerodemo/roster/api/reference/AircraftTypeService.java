package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.reference.ReferenceDtos.AircraftTypeRequest;
import com.aerodemo.roster.api.reference.ReferenceDtos.AircraftTypeResponse;
import com.aerodemo.roster.api.reference.ReferenceDtos.ComplementItem;
import com.aerodemo.roster.persistence.reference.AircraftType;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import com.aerodemo.roster.rules.Position;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AircraftTypeService {

  static final Map<String, String> SORTS = Map.of("code", "code", "name", "name");

  private final AircraftTypeRepository aircraftTypes;
  private final ReferenceMapper mapper;
  private final TransactionTemplate transactions;
  private final AuditService audit;

  public AircraftTypeService(
      AircraftTypeRepository aircraftTypes,
      ReferenceMapper mapper,
      TransactionTemplate transactions,
      AuditService audit) {
    this.aircraftTypes = aircraftTypes;
    this.mapper = mapper;
    this.transactions = transactions;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public PageResponse<AircraftTypeResponse> list(PageQuery page) {
    return PageResponse.of(
        aircraftTypes.findAll(page.toPageable(SORTS, Sort.by("code"))), mapper::toResponse);
  }

  @Transactional(readOnly = true)
  public AircraftTypeResponse get(UUID id) {
    return mapper.toResponse(find(id));
  }

  @Transactional
  public AircraftTypeResponse create(AircraftTypeRequest request) {
    String code = request.code().trim();
    if (aircraftTypes.findByCode(code).isPresent()) {
      throw ApiException.duplicate();
    }
    AircraftTypeResponse created =
        mapper.toResponse(
            aircraftTypes.saveAndFlush(new AircraftType(code, request.name().trim())));
    audit.record(AuditAction.AIRCRAFT_TYPE_CREATED, created.id(), null, null, created);
    return created;
  }

  @Transactional
  public AircraftTypeResponse update(UUID id, long expectedVersion, AircraftTypeRequest request) {
    AircraftType type = find(id);
    ETags.check(expectedVersion, type.getVersion());
    AircraftTypeResponse before = mapper.toResponse(type);
    type.update(request.code().trim(), request.name().trim());
    AircraftTypeResponse after = mapper.toResponse(aircraftTypes.saveAndFlush(type));
    audit.record(AuditAction.AIRCRAFT_TYPE_UPDATED, id, null, before, after);
    return after;
  }

  /**
   * Replaces the whole complement. The type's version is force-incremented at commit, so the
   * response is read in a second transaction to carry the committed version.
   */
  public AircraftTypeResponse replaceComplements(
      UUID id, long expectedVersion, List<ComplementItem> items) {
    Map<Position, Integer> required = new EnumMap<>(Position.class);
    for (ComplementItem item : items) {
      if (required.put(item.position(), item.requiredCount()) != null) {
        throw ApiException.invalid("position", "duplicatePosition");
      }
    }
    transactions.executeWithoutResult(
        status -> {
          AircraftType type =
              aircraftTypes.findForComplementUpdate(id).orElseThrow(ApiException::notFound);
          ETags.check(expectedVersion, type.getVersion());
          AircraftTypeResponse before = mapper.toResponse(type);
          type.replaceComplements(required);
          audit.record(AuditAction.COMPLEMENTS_REPLACED, id, null, before, items);
        });
    // Self-invocation bypasses @Transactional on get(), so the read gets its own transaction.
    return transactions.execute(status -> mapper.toResponse(find(id)));
  }

  private AircraftType find(UUID id) {
    return aircraftTypes.findById(id).orElseThrow(ApiException::notFound);
  }
}
