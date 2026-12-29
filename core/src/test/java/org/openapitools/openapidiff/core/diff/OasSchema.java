package org.openapitools.openapidiff.core.diff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Reads the official JSON Schema of OpenAPI 3.1, to tell which objects exist and which fields each
 * has. Only what the checklists need: names and the rough shape of each field.
 *
 * <p>The schema is split over several files. {@code oas-3.1.json} describes every object except the
 * Schema Object. The Schema Object is JSON Schema 2020-12, which has one file per group of
 * keywords, plus the keywords OpenAPI adds in {@code oas-3.1-meta.json}.
 */
final class OasSchema {

  /** The name used for the document root, which the schema does not list under {@code $defs}. */
  static final String ROOT = "openapi";

  /** Stands for an object whose entries can all have any name. */
  private static final String ANY_NAME = "*";

  /** The schema describes each OAuth flow separately; the specification has one object for all. */
  private static final String OAUTH_FLOW = "oauth-flow";

  private static final String SCHEMA_OBJECT = "schema";
  private static final String OAUTH_FLOWS = "oauth-flows";
  private static final String REFERENCE_SUFFIX = "-or-reference";

  /** Definitions that several objects share; they are not objects of the specification. */
  private static final Set<String> SHARED_PARTS =
      new TreeSet<>(
          Arrays.asList(
              "content",
              "examples",
              "explode-for-form",
              "map-of-strings",
              "specification-extensions"));

  private static final List<String> KEYWORD_FILES =
      Arrays.asList(
          "json-schema-core",
          "json-schema-applicator",
          "json-schema-unevaluated",
          "json-schema-validation",
          "json-schema-format-annotation",
          "json-schema-content",
          "json-schema-meta-data",
          "oas-3.1-meta");

  /** Object name to the folder names of its fields, each with its shape. */
  private final Map<String, Map<String, String>> fields = new TreeMap<>();
  /** Object name to its patterned fields, written as the schema writes them. */
  private final Map<String, Set<String>> patterns = new TreeMap<>();

  static OasSchema load() {
    OasSchema schema = new OasSchema();
    JsonNode oas = read("oas-3.1");
    schema.collect(ROOT, oas, oas);
    oas.path("$defs")
        .fields()
        .forEachRemaining(
            definition -> {
              String name = definition.getKey();
              if (!SHARED_PARTS.contains(name) && !name.endsWith(REFERENCE_SUFFIX)) {
                schema.collect(name, definition.getValue(), oas);
              }
            });
    oas.path("$defs")
        .path(OAUTH_FLOWS)
        .path("$defs")
        .fields()
        .forEachRemaining(flow -> schema.collect(OAUTH_FLOW, flow.getValue(), oas));

    for (String file : KEYWORD_FILES) {
      JsonNode keywords = read(file);
      schema.collect(SCHEMA_OBJECT, keywords, keywords);
    }
    JsonNode meta = read("oas-3.1-meta");
    for (String name : Arrays.asList("discriminator", "xml")) {
      schema.collect(name, meta.path("$defs").path(name), meta);
    }
    // the schema describes this rule in words only
    schema.patterns.get(SCHEMA_OBJECT).add("^x-");
    schema.patterns.forEach(
        (object, names) -> names.forEach(pattern -> schema.nameFreeField(object, pattern)));
    return schema;
  }

  /** Fields whose name is up to the author have no name in the schema, so we give them one. */
  private void nameFreeField(String object, String pattern) {
    Map<String, String> objectFields = fields.get(object);
    if (pattern.equals("^x-")) {
      objectFields.put("extension", "scalar");
    } else if (object.equals("paths")) {
      objectFields.put("path", "object");
    } else if (object.equals("responses")) {
      objectFields.put("status-code", "object");
    } else if (object.equals("callbacks")) {
      objectFields.put("expression", "object");
    } else if (object.equals("security-requirement")) {
      objectFields.put("scheme", "array");
    } else {
      throw new IllegalStateException(
          "Give the free-form field " + pattern + " of " + object + " a folder name");
    }
  }

  Set<String> objects() {
    return Collections.unmodifiableSet(fields.keySet());
  }

  /**
   * Folder name of each field to its shape. The folder name is the field name without {@code $}.
   * The shape is {@code boolean}, {@code array}, {@code map}, {@code object}, {@code scalar},
   * {@code scalar or array}, or for a field that holds schemas {@code schema}, {@code array of
   * schemas} or {@code map of schemas}.
   */
  Map<String, String> fields(String object) {
    return fields.getOrDefault(object, Collections.emptyMap());
  }

  /** Adds the fields of {@code node}, and of every part of the schema that extends it. */
  private void collect(String object, JsonNode node, JsonNode file) {
    Map<String, String> objectFields = fields.computeIfAbsent(object, name -> new TreeMap<>());
    Set<String> objectPatterns = patterns.computeIfAbsent(object, name -> new TreeSet<>());
    node.path("properties")
        .fields()
        .forEachRemaining(
            field ->
                objectFields.putIfAbsent(
                    field.getKey().replace("$", ""), shape(field.getValue(), file)));
    node.path("patternProperties")
        .fieldNames()
        .forEachRemaining(
            pattern -> {
              // the Components Object repeats its field names as a pattern
              if (objectFields.keySet().stream().noneMatch(name -> name.matches(pattern))) {
                objectPatterns.add(pattern);
              }
            });
    if (node.path("additionalProperties").isObject()) {
      objectPatterns.add(ANY_NAME);
    }
    if (node.has("$ref")) {
      collect(object, target(node, file), file);
    }
    for (String keyword : Arrays.asList("allOf", "anyOf", "oneOf", "dependentSchemas")) {
      node.path(keyword).forEach(part -> collect(object, part, file));
    }
    for (String keyword : Arrays.asList("then", "else")) {
      if (node.has(keyword)) {
        collect(object, node.path(keyword), file);
      }
    }
  }

  private static String shape(JsonNode field, JsonNode file) {
    if (field.has("$dynamicRef")) {
      return "schema"; // the only thing the official files refer to this way
    }
    if (field.has("$ref")) {
      String ref = field.path("$ref").asText();
      String name = ref.substring(ref.lastIndexOf('/') + 1);
      boolean keyword = file.path("$id").asText().contains("json-schema.org");
      return keyword || SHARED_PARTS.contains(name) ? shape(target(field, file), file) : "object";
    }
    if (field.has("anyOf")) {
      return "scalar or array";
    }
    String type = field.path("type").asText("");
    if ("boolean".equals(type)) {
      return type;
    }
    if ("array".equals(type)) {
      return field.path("items").has("$dynamicRef") ? "array of schemas" : type;
    }
    if ("object".equals(type)) {
      if (field.path("additionalProperties").has("$dynamicRef")) {
        return "map of schemas";
      }
      return field.has("additionalProperties") || field.has("patternProperties") ? "map" : "object";
    }
    return "scalar";
  }

  /** What a {@code $ref} inside the same file points at. */
  private static JsonNode target(JsonNode node, JsonNode file) {
    String ref = node.path("$ref").asText();
    JsonNode target = file.at(ref.substring(ref.indexOf('#') + 1));
    if (!ref.startsWith("#/") || target.isMissingNode()) {
      throw new IllegalStateException("Cannot follow " + ref);
    }
    return target;
  }

  private static JsonNode read(String name) {
    String resource = "/oas-schemas/" + name + ".json";
    try (InputStream in = OasSchema.class.getResourceAsStream(resource)) {
      return new ObjectMapper().readTree(in);
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + resource, e);
    }
  }
}
