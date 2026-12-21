package com.aerodemo.roster.rules;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Violation messages of PRD 11: one template per code under {@code violation.<CODE>}, with named
 * placeholders {@code {name}} filled from {@link Violation#params()}. The file lives in this
 * package so it cannot clash with another module's {@code messages_id.properties}.
 */
public final class MessageCatalog {

  public static final String RESOURCE = "/com/aerodemo/roster/rules/messages_id.properties";
  private static final String PREFIX = "violation.";
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");

  private final Properties templates;

  public MessageCatalog(Properties templates) {
    this.templates = templates;
  }

  /** The catalog shipped with this module. */
  public static MessageCatalog load() {
    try (InputStream in = MessageCatalog.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Missing " + RESOURCE);
      }
      Properties properties = new Properties();
      properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
      return new MessageCatalog(properties);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Codes that have a template. */
  public Set<String> codes() {
    Set<String> codes = new TreeSet<>();
    for (String key : templates.stringPropertyNames()) {
      if (key.startsWith(PREFIX)) {
        codes.add(key.substring(PREFIX.length()));
      }
    }
    return codes;
  }

  public String template(String code) {
    String template = templates.getProperty(PREFIX + code);
    if (template == null) {
      throw new IllegalStateException("No message template for " + code);
    }
    return template;
  }

  /** Placeholder names of a code's template. */
  public Set<String> placeholders(String code) {
    Set<String> names = new TreeSet<>();
    Matcher matcher = PLACEHOLDER.matcher(template(code));
    while (matcher.find()) {
      names.add(matcher.group(1));
    }
    return names;
  }

  /** Renders a template; a placeholder without a parameter is a programming error. */
  public String render(String code, Map<String, String> params) {
    Matcher matcher = PLACEHOLDER.matcher(template(code));
    StringBuilder out = new StringBuilder();
    while (matcher.find()) {
      String value = params.get(matcher.group(1));
      if (value == null) {
        throw new IllegalStateException("Message " + code + " needs parameter " + matcher.group(1));
      }
      matcher.appendReplacement(out, Matcher.quoteReplacement(value));
    }
    matcher.appendTail(out);
    return out.toString();
  }

  /** The violation with its message rendered. */
  public Violation render(Violation violation) {
    return new Violation(
        violation.code(),
        violation.severity(),
        violation.ruleId(),
        violation.crewId(),
        violation.employeeNo(),
        violation.assignmentIds(),
        violation.pairingIds(),
        violation.windowStart(),
        violation.windowEnd(),
        violation.actual(),
        violation.limit(),
        violation.unit(),
        violation.params(),
        render(violation.code(), violation.params()));
  }
}
