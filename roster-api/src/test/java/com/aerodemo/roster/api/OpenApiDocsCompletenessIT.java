package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Contract freeze (PRD 22.3, M5): every operation documents itself well enough for the phase 2
 * frontend to work from the OpenAPI document alone: a summary and description, a declared tag, an
 * example in the request body, a success response whose body has examples, and its error codes.
 */
class OpenApiDocsCompletenessIT extends AbstractApiIT {

  private static final Set<String> METHODS = Set.of("get", "post", "put", "patch", "delete");

  private JsonNode document() throws Exception {
    return jsonMapper.readTree(
        body(mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()));
  }

  @Test
  void everyOperationIsFullyDocumented() throws Exception {
    JsonNode document = document();
    JsonNode schemas = document.at("/components/schemas");
    Set<String> declaredTags = new HashSet<>();
    document.get("tags").forEach(tag -> declaredTags.add(tag.get("name").asString()));
    List<String> gaps = new ArrayList<>();

    for (Map.Entry<String, JsonNode> path : document.get("paths").properties()) {
      for (Map.Entry<String, JsonNode> entry : path.getValue().properties()) {
        if (!METHODS.contains(entry.getKey())) {
          continue;
        }
        String name = entry.getKey().toUpperCase() + " " + path.getKey();
        JsonNode operation = entry.getValue();
        if (operation.path("summary").asString("").isBlank()) {
          gaps.add(name + ": summary");
        }
        if (operation.path("description").asString("").isBlank()) {
          gaps.add(name + ": description");
        }
        if (operation.path("x-roles").isEmpty()) {
          gaps.add(name + ": x-roles");
        }
        JsonNode tags = operation.path("tags");
        if (tags.isEmpty() || !declaredTags.contains(tags.get(0).asString())) {
          gaps.add(name + ": declared tag");
        }
        JsonNode requestBody = operation.path("requestBody");
        if (!requestBody.isMissingNode()
            && !hasExample(firstSchema(requestBody.path("content")), schemas, 0)) {
          gaps.add(name + ": request example");
        }
        JsonNode success = successResponse(operation.path("responses"));
        if (success == null) {
          gaps.add(name + ": success response");
        } else if (success.has("content")
            && !hasExample(firstSchema(success.path("content")), schemas, 0)) {
          gaps.add(name + ": response example");
        }
        boolean documentsErrors = false;
        for (Map.Entry<String, JsonNode> response : operation.path("responses").properties()) {
          if (response.getKey().startsWith("4")
              && !response.getValue().at("/content/application~1json/examples").isEmpty()) {
            documentsErrors = true;
          }
        }
        if (!documentsErrors) {
          gaps.add(name + ": error codes");
        }
      }
    }

    assertThat(gaps).as("undocumented parts of the frozen contract").isEmpty();
  }

  /** The M5 groups are part of the contract with their PRD tags. */
  @Test
  void requestAndSolverEndpointsAreInTheContract() throws Exception {
    JsonNode paths = document().get("paths");

    assertThat(paths.at("/~1api~1v1~1leave-requests/post/tags/0").asString()).isEqualTo("leave");
    assertThat(paths.at("/~1api~1v1~1leave-requests/post/x-roles").toString())
        .isEqualTo("[\"CREW\"]");
    assertThat(paths.at("/~1api~1v1~1auth~1login/post/x-roles").toString())
        .isEqualTo("[\"PUBLIC\"]");
    assertThat(paths.at("/~1api~1v1~1leave-requests/post/responses/201").isMissingNode()).isFalse();
    assertThat(paths.at("/~1api~1v1~1swap-requests/post/responses/201").isMissingNode()).isFalse();
    assertThat(paths.at("/~1api~1v1~1swap-requests~1{id}~1approve/post/tags/0").asString())
        .isEqualTo("swaps");
    assertThat(
            paths
                .at("/~1api~1v1~1roster-periods~1{periodId}~1solver-runs/post/responses/202")
                .isMissingNode())
        .isFalse();
    assertThat(
            paths
                .at(
                    "/~1api~1v1~1roster-periods~1{periodId}~1solver-runs/post/responses/409/content"
                        + "/application~1json/examples/SOLVER_RUN_ACTIVE")
                .isMissingNode())
        .isFalse();
    assertThat(
            paths
                .at(
                    "/~1api~1v1~1swap-requests/post/responses/422/content/application~1json"
                        + "/examples/SWAP_ILLEGAL")
                .isMissingNode())
        .isFalse();
    assertThat(
            paths
                .at(
                    "/~1api~1v1~1leave-requests~1{id}~1approve/post/responses/422/content"
                        + "/application~1json/examples/LEAVE_CONFLICTS_WITH_ASSIGNMENTS")
                .isMissingNode())
        .isFalse();
  }

  private static JsonNode successResponse(JsonNode responses) {
    for (Map.Entry<String, JsonNode> response : responses.properties()) {
      if (response.getKey().startsWith("2")) {
        return response.getValue();
      }
    }
    return null;
  }

  private static JsonNode firstSchema(JsonNode content) {
    for (Map.Entry<String, JsonNode> media : content.properties()) {
      return media.getValue().path("schema");
    }
    return null;
  }

  /** True when the schema, or anything it is built from, carries an example. */
  private static boolean hasExample(JsonNode schema, JsonNode schemas, int depth) {
    if (schema == null || schema.isMissingNode() || depth > 6) {
      return false;
    }
    if (schema.has("$ref")) {
      String ref = schema.get("$ref").asString();
      return hasExample(schemas.path(ref.substring(ref.lastIndexOf('/') + 1)), schemas, depth + 1);
    }
    if (schema.has("example") || schema.has("examples")) {
      return true;
    }
    for (String combinator : List.of("allOf", "oneOf", "anyOf")) {
      for (JsonNode part : schema.path(combinator)) {
        if (hasExample(part, schemas, depth + 1)) {
          return true;
        }
      }
    }
    for (Map.Entry<String, JsonNode> property : schema.path("properties").properties()) {
      if (hasExample(property.getValue(), schemas, depth + 1)) {
        return true;
      }
    }
    return hasExample(schema.path("items"), schemas, depth + 1);
  }
}
