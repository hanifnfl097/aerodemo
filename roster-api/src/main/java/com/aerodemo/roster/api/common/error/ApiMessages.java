package com.aerodemo.roster.api.common.error;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.stereotype.Component;

/**
 * User-facing texts in Indonesian from {@code messages_id.properties}. Placeholders are named
 * ({@code {max}}) and filled from constraint attributes, not positional MessageFormat arguments.
 */
@Component
public class ApiMessages {

  static final Locale INDONESIAN = Locale.forLanguageTag("id");

  private final ResourceBundleMessageSource source = new ResourceBundleMessageSource();

  public ApiMessages() {
    source.setBasename("messages");
    source.setDefaultEncoding(StandardCharsets.UTF_8.name());
    source.setFallbackToSystemLocale(false);
    source.setUseCodeAsDefaultMessage(false);
  }

  public String error(ErrorCode code) {
    return source.getMessage(code.messageKey(), null, INDONESIAN);
  }

  /** Text of {@code validation.<key>}, or the generic validation text for an unknown key. */
  public String issue(String key, Map<String, Object> attributes) {
    String text =
        source.getMessage(
            "validation." + key,
            null,
            source.getMessage("validation.invalid", null, INDONESIAN),
            INDONESIAN);
    String result = text;
    for (Map.Entry<String, Object> attribute : attributes.entrySet()) {
      result = result.replace("{" + attribute.getKey() + "}", String.valueOf(attribute.getValue()));
    }
    return result;
  }

  public String issue(String key) {
    return issue(key, Map.of());
  }

  /** Text of {@code violation.<code>} with its named placeholders filled from {@code params}. */
  public String violation(String code, Map<String, String> params) {
    String result = source.getMessage("violation." + code, null, code, INDONESIAN);
    for (Map.Entry<String, String> param : params.entrySet()) {
      result = result.replace("{" + param.getKey() + "}", param.getValue());
    }
    return result;
  }
}
