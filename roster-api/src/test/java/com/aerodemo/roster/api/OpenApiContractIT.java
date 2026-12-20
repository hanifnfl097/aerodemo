package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;

/**
 * Keeps docs/api/openapi.json in step with the code (PRD 22: "OpenAPI ter-update"). Run with {@code
 * -Dopenapi.update=true} to rewrite the file after an intended API change.
 */
class OpenApiContractIT extends AbstractApiIT {

  private static final Path CONTRACT = Path.of("..", "docs", "api", "openapi.json");

  @Test
  void generatedDocumentMatchesCommittedContract() throws Exception {
    String raw = body(mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn());
    JsonNode document = jsonMapper.readTree(raw);
    String pretty =
        jsonMapper
                .writer()
                .with(SerializationFeature.INDENT_OUTPUT)
                .writeValueAsString(document)
                .replace("\r\n", "\n")
            + "\n";

    if (Boolean.getBoolean("openapi.update")) {
      Files.createDirectories(CONTRACT.getParent());
      Files.writeString(CONTRACT, pretty, StandardCharsets.UTF_8);
    }

    assertThat(CONTRACT)
        .as("docs/api/openapi.json is stale; rerun with -Dopenapi.update=true and commit it")
        .exists();
    assertThat(Files.readString(CONTRACT, StandardCharsets.UTF_8).replace("\r\n", "\n"))
        .isEqualTo(pretty);
  }

  @Test
  void documentHasTagsSecurityAndErrorResponses() throws Exception {
    JsonNode document =
        jsonMapper.readTree(
            body(mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()));

    assertThat(document.at("/components/securitySchemes/bearerAuth/scheme").asString())
        .isEqualTo("bearer");
    assertThat(document.at("/components/schemas/ApiError").isMissingNode()).isFalse();
    assertThat(document.at("/paths/~1api~1v1~1auth~1login/post/security").isArray()).isTrue();
    assertThat(document.at("/paths/~1api~1v1~1auth~1login/post/responses/423").isMissingNode())
        .isFalse();
    assertThat(document.at("/paths/~1api~1v1~1users/get/responses/403").isMissingNode()).isFalse();
    assertThat(
            document.at("/paths/~1api~1v1~1crew-members~1{id}/put/responses/428").isMissingNode())
        .isFalse();
    assertThat(document.at("/paths/~1api~1v1~1crew-members/get/tags/0").asString())
        .isEqualTo("crew");
  }
}
