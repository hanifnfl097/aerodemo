package com.aerodemo.roster.api.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.2: airports, aircraft types and complements. */
class ReferenceIT extends AbstractApiIT {

  private static Map<String, Object> airport(String iata, String icao, String timezone) {
    Map<String, Object> body = new HashMap<>();
    body.put("iataCode", iata);
    body.put("icaoCode", icao);
    body.put("name", "Bandara Fiktif");
    body.put("city", "Kota Fiktif");
    body.put("timezone", timezone);
    return body;
  }

  @Test
  void everyRoleListsAirportsAndCanSearch() throws Exception {
    for (String role : List.of(ADMIN, SCHEDULER, CREW)) {
      mockMvc
          .perform(as(role, get("/api/v1/airports")))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.page.totalElements").value(9))
          .andExpect(jsonPath("$.content[0].iataCode").value("BPN"));
    }
    mockMvc
        .perform(as(CREW, get("/api/v1/airports?q=surabaya")))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].iataCode").value("SUB"))
        .andExpect(jsonPath("$.content[0].icaoCode").value("WARR"))
        .andExpect(jsonPath("$.content[0].timezone").value("Asia/Jakarta"));
    mockMvc
        .perform(as(CREW, get("/api/v1/airports?q=wadd")))
        .andExpect(jsonPath("$.content[0].iataCode").value("DPS"));
    mockMvc
        .perform(as(CREW, get("/api/v1/airports?sort=city,desc&size=1")))
        .andExpect(jsonPath("$.content[0].city").value("Yogyakarta"))
        .andExpect(jsonPath("$.page.totalPages").value(9));
  }

  @Test
  void airportDetailCarriesETag() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/airports/" + airportId("CGK"))))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.icaoCode").value("WIII"));
    mockMvc
        .perform(as(CREW, get("/api/v1/airports/" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  @Test
  void adminCreatesAirportWithUpperCaseCodes() throws Exception {
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/airports")), airport("lop", "wadl", "Asia/Makassar")))
        .andExpect(status().isCreated())
        .andExpect(header().exists(HttpHeaders.LOCATION))
        .andExpect(jsonPath("$.iataCode").value("LOP"))
        .andExpect(jsonPath("$.icaoCode").value("WADL"));
  }

  @Test
  void airportWithoutIcaoIsAllowed() throws Exception {
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/airports")), airport("XAA", null, "Asia/Jayapura")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.icaoCode").doesNotExist());
  }

  @Test
  void duplicateAirportCodesConflict() throws Exception {
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/airports")), airport("CGK", null, "Asia/Jakarta")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/airports")), airport("XAB", "WIII", "Asia/Jakarta")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void airportValidation() throws Exception {
    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/airports")), airport("XAC", null, "+07:00")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("timezone"))
        .andExpect(jsonPath("$.details[0].issue").value("bukan nama zona IANA yang dikenal"));
    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/airports")), airport("XA", null, "Asia/Jakarta")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("iataCode"));
  }

  @Test
  void adminUpdatesAirportWithIfMatch() throws Exception {
    UUID id = airportId("PDG");
    Map<String, Object> body = airport("PDG", "WIEE", "Asia/Jakarta");
    body.put("name", "Bandara Minangkabau (diperbarui)");

    mockMvc
        .perform(withJson(as(ADMIN, put("/api/v1/airports/" + id)), body))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/airports/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.name").value("Bandara Minangkabau (diperbarui)"));
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/airports/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.currentVersion").value(1));
  }

  @Test
  void aircraftTypesListIncludesComplementsInPositionOrder() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/aircraft-types")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].code").value("A320"))
        .andExpect(jsonPath("$.content[0].complements.length()").value(4))
        .andExpect(jsonPath("$.content[0].complements[0].position").value("CAPTAIN"))
        .andExpect(jsonPath("$.content[0].complements[3].position").value("FLIGHT_ATTENDANT"))
        .andExpect(jsonPath("$.content[0].complements[3].requiredCount").value(3));
  }

  @Test
  void adminCreatesAndRenamesAircraftType() throws Exception {
    MvcResult created =
        mockMvc
            .perform(
                withJson(
                    as(ADMIN, post("/api/v1/aircraft-types")),
                    Map.of("code", "A321", "name", "Airbus A321 (fiktif)")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.complements.length()").value(0))
            .andReturn();
    String id = read(created, "$.id");

    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + id)),
                    Map.of("code", "A321", "name", "Airbus A321neo (fiktif)"))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Airbus A321neo (fiktif)"))
        .andExpect(jsonPath("$.version").value(1));

    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/aircraft-types")), Map.of("code", "A321", "name", "lagi")))
        .andExpect(status().isConflict());
  }

  @Test
  void replacingComplementsBumpsTheTypeVersion() throws Exception {
    UUID id = aircraftTypeId("A320");
    List<Map<String, Object>> complement =
        List.of(
            Map.of("position", "CAPTAIN", "requiredCount", 1),
            Map.of("position", "FIRST_OFFICER", "requiredCount", 1),
            Map.of("position", "FLIGHT_ATTENDANT", "requiredCount", 4));

    MvcResult result =
        mockMvc
            .perform(
                withJson(
                        as(ADMIN, put("/api/v1/aircraft-types/" + id + "/complements")), complement)
                    .header(HttpHeaders.IF_MATCH, "\"0\""))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.complements.length()").value(3))
            .andExpect(jsonPath("$.complements[2].position").value("FLIGHT_ATTENDANT"))
            .andExpect(jsonPath("$.complements[2].requiredCount").value(4))
            .andReturn();

    long version = etagVersion(result);
    assertThat(version).isPositive().isEqualTo(versionOf("aircraft_types", id));
    assertThat(read(result, "$.version").toString()).isEqualTo(Long.toString(version));

    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/aircraft-types/" + id + "/complements")), complement)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
  }

  @Test
  void complementValidation() throws Exception {
    UUID id = aircraftTypeId("A320");

    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + id + "/complements")),
                    List.of(
                        Map.of("position", "CAPTAIN", "requiredCount", 1),
                        Map.of("position", "CAPTAIN", "requiredCount", 2)))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].issue").value("posisi tidak boleh berulang"));
    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + id + "/complements")),
                    List.of(Map.of("position", "CAPTAIN", "requiredCount", 0)))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value("items[0].requiredCount"));
    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + id + "/complements")),
                    List.of(Map.of("position", "PILOT", "requiredCount", 1)))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }
}
