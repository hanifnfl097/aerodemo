package com.aerodemo.roster.api.common.docs;

import com.aerodemo.roster.api.common.error.ApiError;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.api.common.error.ErrorCode;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.prepost.PreAuthorize;

/** OpenAPI document: tags of PRD 13, bearer security and ApiError responses per endpoint. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  public static final String BEARER = "bearerAuth";

  /** Shared by every endpoint, so not repeated in each {@link ErrorResponses}. */
  private static final Set<ErrorCode> COMMON =
      EnumSet.of(ErrorCode.RATE_LIMITED, ErrorCode.INTERNAL_ERROR);

  private static final String PUBLIC = "permitAll()";

  /** Operation extension listing the roles that may call it, for the phase 2 frontend. */
  public static final String ROLES_EXTENSION = "x-roles";

  private static final Pattern ROLE = Pattern.compile("'(ADMIN|SCHEDULER|CREW)'");

  @Bean
  OpenAPI rosterOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Crew Roster Manager API")
                .version("v1")
                .description(
                    "Backend fase 1 Crew Roster Manager untuk AeroDemo Airways (maskapai dan data"
                        + " fiktif). Login lewat POST /api/v1/auth/login, lalu tempel accessToken"
                        + " ke tombol Authorize."))
        // Relative, so Swagger UI calls whichever host served it and the contract file is stable.
        .servers(List.of(new Server().url("/")))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER))
        .tags(
            List.of(
                new Tag().name("auth").description("Login, refresh token, logout, profil"),
                new Tag().name("users").description("Pengelolaan akun (ADMIN)"),
                new Tag().name("reference").description("Bandara, tipe pesawat, komplemen"),
                new Tag().name("crew").description("Kru, kualifikasi, kredensial, absensi"),
                new Tag().name("roster-periods").description("Periode roster"),
                new Tag().name("flights").description("Penerbangan dalam periode"),
                new Tag().name("pairings").description("Pairing, leg, duty, kandidat kru"),
                new Tag().name("assignments").description("Penugasan kru ke slot pairing"),
                new Tag().name("schedule").description("Jadwal dan batas jam kru, iCal"),
                new Tag().name("leave").description("Pengajuan dan keputusan cuti"),
                new Tag().name("swaps").description("Tukar jadwal antarkru"),
                new Tag().name("solver").description("Solver roster otomatis (CP-SAT)"),
                new Tag().name("notifications").description("Notifikasi milik pengguna"),
                new Tag().name("reports").description("Laporan beban kerja"),
                new Tag().name("ops").description("Operasional demo (ADMIN)"),
                new Tag().name("audit").description("Jejak audit (hanya baca)")));
  }

  /** Registers the ApiError schema, which only appears through the responses added below. */
  @Bean
  OpenApiCustomizer apiErrorSchema() {
    return openApi -> {
      Map<String, Schema> schemas =
          ModelConverters.getInstance().readAll(new AnnotatedType(ApiError.class));
      schemas.forEach(openApi.getComponents()::addSchemas);
    };
  }

  @Bean
  OperationCustomizer errorResponses(ApiMessages messages) {
    return (operation, handlerMethod) -> {
      Set<ErrorCode> codes = EnumSet.copyOf(COMMON);
      PreAuthorize access = handlerMethod.getMethodAnnotation(PreAuthorize.class);
      if (access == null) {
        access = handlerMethod.getBeanType().getAnnotation(PreAuthorize.class);
      }
      boolean isPublic = access != null && PUBLIC.equals(access.value());
      operation.addExtension(ROLES_EXTENSION, roles(access));
      if (isPublic) {
        operation.setSecurity(List.of());
      } else {
        codes.add(ErrorCode.UNAUTHENTICATED);
      }
      ErrorResponses declared = handlerMethod.getMethodAnnotation(ErrorResponses.class);
      if (declared != null) {
        codes.addAll(List.of(declared.value()));
      }

      Map<Integer, List<ErrorCode>> byStatus = new TreeMap<>();
      for (ErrorCode code : codes) {
        byStatus.computeIfAbsent(code.status().value(), s -> new ArrayList<>()).add(code);
      }
      ApiResponses responses = operation.getResponses();
      byStatus.forEach(
          (status, group) ->
              responses.addApiResponse(String.valueOf(status), response(group, messages)));
      return operation;
    };
  }

  /**
   * The roles of PRD 14 allowed to call the operation, as the {@code x-roles} extension: {@code
   * ["PUBLIC"]} for open endpoints, all three roles for any logged-in user.
   */
  static List<String> roles(PreAuthorize access) {
    if (access == null) {
      throw new IllegalStateException("every endpoint declares @PreAuthorize");
    }
    String expression = access.value();
    if (PUBLIC.equals(expression)) {
      return List.of("PUBLIC");
    }
    if ("isAuthenticated()".equals(expression)) {
      return List.of("ADMIN", "SCHEDULER", "CREW");
    }
    Matcher role = ROLE.matcher(expression);
    List<String> roles = new ArrayList<>();
    while (role.find()) {
      roles.add(role.group(1));
    }
    if (roles.isEmpty()) {
      throw new IllegalStateException("cannot read roles from @PreAuthorize: " + expression);
    }
    return List.copyOf(roles);
  }

  private static ApiResponse response(List<ErrorCode> codes, ApiMessages messages) {
    MediaType json = new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiError"));
    Map<String, Example> examples = new LinkedHashMap<>();
    for (ErrorCode code : codes) {
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("status", code.status().value());
      body.put("code", code.name());
      body.put("message", messages.error(code));
      body.put("requestId", "b1c6f0d2-1a5e-4f0a-9b0e-3c1d2a7f9e11");
      body.put("timestamp", "2027-01-05T03:15:00Z");
      if (code == ErrorCode.VERSION_CONFLICT) {
        body.put("currentVersion", 4);
      }
      if (code == ErrorCode.VALIDATION_FAILED) {
        body.put("details", List.of(Map.of("field", "username", "issue", "wajib diisi")));
      }
      examples.put(code.name(), new Example().value(body));
    }
    json.setExamples(examples);
    String description = String.join(", ", codes.stream().map(ErrorCode::name).toList());
    return new ApiResponse()
        .description(description)
        .content(new Content().addMediaType("application/json", json));
  }
}
