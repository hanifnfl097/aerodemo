package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.reference.ReferenceDtos.AircraftTypeResponse;
import com.aerodemo.roster.api.reference.ReferenceDtos.AirportResponse;
import com.aerodemo.roster.api.reference.ReferenceDtos.ComplementItem;
import com.aerodemo.roster.persistence.reference.AircraftType;
import com.aerodemo.roster.persistence.reference.AircraftTypeComplement;
import com.aerodemo.roster.persistence.reference.Airport;
import java.util.Comparator;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper
interface ReferenceMapper {

  AirportResponse toResponse(Airport airport);

  ComplementItem toItem(AircraftTypeComplement complement);

  default AircraftTypeResponse toResponse(AircraftType type) {
    List<ComplementItem> complements =
        type.getComplements().stream()
            .sorted(Comparator.comparing(AircraftTypeComplement::getPosition))
            .map(this::toItem)
            .toList();
    return new AircraftTypeResponse(
        type.getId(), type.getCode(), type.getName(), complements, type.getVersion());
  }
}
