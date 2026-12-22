package org.openapitools.openapidiff.core.diff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the official JSON Schema of an OpenAPI version, to tell which objects exist and which
 * fields each has. Only what the checklists need: names and the rough shape of each field.
 */
final class OasSchema {

  /** The name used for the document root, which the schema does not list under definitions. */
  static final String ROOT = "OpenAPI";

  /** The pseudo-field for an object whose entries are all free-form names. */
  static final String ANY_NAME = "*";

  /** A pattern that is only a choice of names, such as the HTTP methods of a path item. */
  private static final Pattern NAME_CHOICE = Pattern.compile("\\^\\((\\w+(?:\\|\\w+)*)\\)\\$");

  private final JsonNode root;

  private OasSchema(JsonNode root) {
    this.root = root;
  }

  /** The schema for the given version, or null when none is bundled. */
  static OasSchema forVersion(String version) {
    String resource = "/oas-schemas/oas-" + version + ".json";
    try (InputStream in = OasSchema.class.getResourceAsStream(resource)) {
      return in == null ? null : new OasSchema(new ObjectMapper().readTree(in));
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + resource, e);
    }
  }

  Set<String> definitions() {
    Set<String> names = new TreeSet<>();
    names.add(ROOT);
    root.path("definitions").fieldNames().forEachRemaining(names::add);
    return names;
  }

  boolean has(String definition) {
    return definitions().contains(definition);
  }

  /**
   * Field name to shape: {@code boolean}, {@code array}, {@code map}, {@code object} or {@code
   * scalar}. Includes the names of a pattern that is only a choice of names.
   */
  Map<String, String> properties(String definition) {
    JsonNode node = node(definition);
    Map<String, String> properties = new TreeMap<>();
    Iterator<Map.Entry<String, JsonNode>> fields = node.path("properties").fields();
    while (fields.hasNext()) {
      Map.Entry<String, JsonNode> field = fields.next();
      properties.put(field.getKey(), shape(field.getValue()));
    }
    Iterator<Map.Entry<String, JsonNode>> patterns = node.path("patternProperties").fields();
    while (patterns.hasNext()) {
      Map.Entry<String, JsonNode> pattern = patterns.next();
      Matcher choice = NAME_CHOICE.matcher(pattern.getKey());
      if (choice.matches()) {
        for (String name : choice.group(1).split("\\|")) {
          properties.put(name, shape(pattern.getValue()));
        }
      }
    }
    return properties;
  }

  /**
   * The patterned fields of a definition, written as the schema writes them, plus {@link #ANY_NAME}
   * when every other name is allowed.
   */
  Set<String> patterns(String definition) {
    JsonNode node = node(definition);
    Set<String> patterns = new TreeSet<>();
    node.path("patternProperties")
        .fieldNames()
        .forEachRemaining(
            pattern -> {
              if (!NAME_CHOICE.matcher(pattern).matches()) {
                patterns.add(pattern);
              }
            });
    if (node.path("additionalProperties").isObject()) {
      patterns.add(ANY_NAME);
    }
    return patterns;
  }

  private JsonNode node(String definition) {
    return ROOT.equals(definition) ? root : root.path("definitions").path(definition);
  }

  private static String shape(JsonNode property) {
    if (property.has("$ref") || property.has("oneOf") || property.has("anyOf")) {
      return "object";
    }
    String type = property.path("type").asText("");
    if ("boolean".equals(type) || "array".equals(type)) {
      return type;
    }
    if ("object".equals(type)) {
      boolean entries = property.has("additionalProperties") || property.has("patternProperties");
      return entries ? "map" : "object";
    }
    return "scalar";
  }
}
