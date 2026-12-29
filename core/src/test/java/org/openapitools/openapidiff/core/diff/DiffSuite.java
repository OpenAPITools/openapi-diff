package org.openapitools.openapidiff.core.diff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.openapitools.openapidiff.core.model.DiffResult;

/**
 * Loads the spec-driven case suite from {@code src/test/resources/diff}.
 *
 * <p>Every area has a {@code checklist.yaml} naming its cases, and every case is a folder with
 * {@code old.yaml}, {@code new.yaml} and {@code expected.yaml}. See {@code TESTING.md} in the
 * project root.
 */
final class DiffSuite {

  static final String CHECKLIST_FILE = "checklist.yaml";
  static final String OLD_FILE = "old.yaml";
  static final String NEW_FILE = "new.yaml";
  static final String EXPECTED_FILE = "expected.yaml";

  private static final List<String> CASE_FILES = Arrays.asList(OLD_FILE, NEW_FILE, EXPECTED_FILE);

  /** The folder for cases that are not about one field. */
  static final String OTHER = "other";

  /** Allowed in every object: the case is about the {@code $ref} used in its place. */
  private static final String REF = "ref";

  static final OasSchema SCHEMA = OasSchema.load();

  private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
  private static final Set<String> OBJECT_KEYS =
      new TreeSet<>(
          Arrays.asList(
              "title", "reference", "limits", "not-applicable", "extra-cases", "known-failures"));
  private static final Set<String> CONVERSION_KEYS =
      new TreeSet<>(Arrays.asList("title", "reference", "cases", "known-failures"));
  private static final Set<String> EXPECTED_KEYS =
      new TreeSet<>(Arrays.asList("changed", "operations", "added", "removed", "result", "note"));

  private DiffSuite() {}

  /**
   * The case folder in the source tree when Maven runs from the module directory, so that deleted
   * cases do not linger as stale copies under {@code target/}; the classpath copy otherwise.
   */
  static Path root() {
    Path source = Paths.get("src", "test", "resources", "diff");
    if (Files.isDirectory(source)) {
      return source.toAbsolutePath();
    }
    return testClasses().resolve("diff");
  }

  /** The directory that holds the compiled test classes. */
  static Path testClasses() {
    URL url = DiffSuite.class.getResource("/diff");
    if (url == null) {
      throw new IllegalStateException("diff/ not found on the test classpath");
    }
    try {
      return Paths.get(url.toURI()).getParent();
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The version all field cases are written in. */
  static final String VERSION = "3.1";

  /** One edit to one field: {@code fields/<object>/<field>/<case>}. */
  static final String FIELDS = "fields";

  /** Folder for conversion cases: {@code conversions/<old>-to-<new>/<case>}. */
  static final String CONVERSIONS = "conversions";

  static List<Area> areas() {
    List<Area> areas = new ArrayList<>();
    directories(root().resolve(FIELDS)).forEach(dir -> areas.add(loadObject(dir)));
    directories(root().resolve(CONVERSIONS)).forEach(dir -> areas.add(loadConversion(dir)));
    return areas;
  }

  /** The cases every field must have, by the kind of value the schema says it holds. */
  static List<String> requiredCases(String shape, boolean limit) {
    switch (shape) {
      case "boolean":
        return Arrays.asList("set", "unset");
      case "object":
        return Arrays.asList("added", "removed");
      case "array":
        return Arrays.asList("added", "removed", "item-added", "item-removed");
      case "array of schemas":
        return Arrays.asList("added", "removed", "item-added", "item-removed", "item-changed");
      case "map":
        return Arrays.asList("added", "removed", "entry-added", "entry-removed");
      case "map of schemas":
        return Arrays.asList("added", "removed", "entry-added", "entry-removed", "entry-changed");
      default:
        return limit
            ? Arrays.asList("added", "removed", "increased", "decreased")
            : Arrays.asList("added", "removed", "changed");
    }
  }

  /** The first line a document of the given version must start with. */
  private static String firstLine(String version) {
    return "2.0".equals(version) ? "swagger: \"2.0\"" : "openapi: " + version + ".";
  }

  private static Area loadObject(Path dir) {
    Area area = new Area(dir);
    JsonNode checklist = readChecklist(area, OBJECT_KEYS);
    Map<String, String> fields = SCHEMA.fields(dir.getFileName().toString());

    Set<String> limits = new TreeSet<>();
    checklist.path("limits").forEach(limit -> limits.add(limit.asText()));
    for (String limit : limits) {
      if (!"scalar".equals(fields.get(limit))) {
        area.problems.add("limits: " + limit + " is not a field with a single value");
      }
    }
    fields.forEach(
        (field, shape) ->
            requiredCases(shape, limits.contains(field))
                .forEach(name -> area.required.add(field + "/" + name)));
    area.rows.addAll(area.required);

    area.extras.putAll(stringMap(area, checklist, "extra-cases"));
    area.extras.forEach(
        (name, description) -> {
          String field = name.replaceFirst("/.*", "");
          if (!name.matches("[^/]+/[^/]+")) {
            area.problems.add("extra-cases: " + name + " must be <field>/<case>");
          } else if (!isFieldFolder(fields, field)) {
            area.problems.add("extra-cases: " + field + " is not a field of this object");
          } else if (area.required.contains(name)) {
            area.problems.add("extra-cases: " + name + " is required anyway, do not list it");
          } else if (description.isEmpty()) {
            area.problems.add("extra-cases: " + name + " needs a description");
          }
          area.rows.add(name);
        });

    stringMap(area, checklist, "not-applicable")
        .forEach(
            (name, reason) -> {
              if (fields.containsKey(name)) {
                // the reason is for the whole field
                area.required.stream()
                    .filter(row -> row.startsWith(name + "/"))
                    .forEach(row -> area.skips.put(row, reason));
              } else {
                area.skips.put(name, reason);
              }
            });

    for (Path fieldDir : directories(dir)) {
      String field = fieldDir.getFileName().toString();
      if (!isFieldFolder(fields, field)) {
        area.problems.add(field + " is not a field of this object");
      }
      onlyFolders(area, fieldDir);
      for (Path caseDir : directories(fieldDir)) {
        String name = field + "/" + caseDir.getFileName();
        area.cases.put(name, loadCase(area, caseDir, name));
      }
    }
    return area;
  }

  private static boolean isFieldFolder(Map<String, String> fields, String name) {
    return fields.containsKey(name) || name.equals(REF) || name.equals(OTHER);
  }

  private static Area loadConversion(Path dir) {
    Area area = new Area(dir);
    JsonNode checklist = readChecklist(area, CONVERSION_KEYS);
    area.extras.putAll(stringMap(area, checklist, "cases"));
    area.rows.addAll(area.extras.keySet());
    for (Path caseDir : directories(dir)) {
      String name = caseDir.getFileName().toString();
      area.cases.put(name, loadCase(area, caseDir, name));
    }
    return area;
  }

  /** Reads what both kinds of checklist share, and returns the rest for the caller to read. */
  private static JsonNode readChecklist(Area area, Set<String> keys) {
    onlyFolders(area, area.dir);
    Path file = area.dir.resolve(CHECKLIST_FILE);
    if (!Files.isRegularFile(file)) {
      area.problems.add("missing " + CHECKLIST_FILE);
      return MissingNode.getInstance();
    }
    JsonNode node = readYaml(file);
    if (node == null || !node.isObject()) {
      area.problems.add(CHECKLIST_FILE + " must be a mapping");
      return MissingNode.getInstance();
    }
    unknownKeys(node, keys)
        .forEach(key -> area.problems.add(CHECKLIST_FILE + ": unknown key '" + key + "'"));
    area.object = node.path("title").asText("");
    if (area.object.isEmpty()) {
      area.problems.add(CHECKLIST_FILE + ": 'title' is required");
    }
    area.knownFailures.putAll(stringMap(area, node, "known-failures"));
    return node;
  }

  /** Reports files that are not a checklist or part of a case. */
  private static void onlyFolders(Area area, Path dir) {
    try (Stream<Path> children = Files.list(dir)) {
      children
          .filter(child -> !Files.isDirectory(child))
          .filter(child -> !child.equals(area.dir.resolve(CHECKLIST_FILE)))
          .forEach(child -> area.problems.add("unexpected " + area.dir.relativize(child)));
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Case loadCase(Area area, Path dir, String name) {
    Case testCase = new Case(area, dir, name);
    for (String file : CASE_FILES) {
      if (!Files.isRegularFile(dir.resolve(file))) {
        testCase.problems.add("missing " + file);
      }
    }
    for (String file : children(dir)) {
      if (!CASE_FILES.contains(file)) {
        testCase.problems.add("unexpected " + file + ": a case is only " + CASE_FILES);
      }
    }
    if (!testCase.problems.isEmpty()) {
      return testCase;
    }
    JsonNode expected;
    try {
      expected = readYaml(dir.resolve(EXPECTED_FILE));
    } catch (IllegalStateException e) {
      testCase.problems.add(e.getMessage());
      return testCase;
    }
    if (expected == null || !expected.isObject()) {
      testCase.problems.add(EXPECTED_FILE + " must be a mapping");
      return testCase;
    }
    unknownKeys(expected, EXPECTED_KEYS)
        .forEach(key -> testCase.problems.add(EXPECTED_FILE + ": unknown key '" + key + "'"));
    if (!expected.path("changed").isBoolean()) {
      testCase.problems.add(EXPECTED_FILE + ": 'changed' (true or false) is required");
    }
    testCase.changed = expected.path("changed").asBoolean();
    loadOperations(testCase, expected.path("operations"));
    loadVerdict(testCase, expected);
    testCase.added = stringSet(testCase, expected.path("added"), "added");
    testCase.removed = stringSet(testCase, expected.path("removed"), "removed");
    return testCase;
  }

  /** Phase 1 form: a list of operations. Phase 2 form: a mapping of operation to its verdict. */
  private static void loadOperations(Case testCase, JsonNode node) {
    if (node.isObject()) {
      node.fields()
          .forEachRemaining(
              entry -> {
                testCase.operations.add(entry.getKey());
                testCase.operationResults.put(
                    entry.getKey(), verdict(testCase, entry.getValue().asText(), entry.getKey()));
              });
    } else {
      testCase.operations = stringSet(testCase, node, "operations");
    }
  }

  private static void loadVerdict(Case testCase, JsonNode expected) {
    if (expected.has("result")) {
      testCase.result = verdict(testCase, expected.path("result").asText(), "result");
    }
    if (!testCase.hasVerdict()) {
      if (!testCase.operationResults.isEmpty()) {
        testCase.problems.add(EXPECTED_FILE + ": 'result' is required with operation verdicts");
      }
      return;
    }
    if (!testCase.changed) {
      testCase.problems.add(EXPECTED_FILE + ": 'result' is not allowed when changed is false");
    }
    if (testCase.operationResults.size() != testCase.operations.size()) {
      testCase.problems.add(EXPECTED_FILE + ": with 'result', operations must map to a verdict");
    }
  }

  private static DiffResult verdict(Case testCase, String text, String where) {
    for (DiffResult result : DiffResult.values()) {
      if (result != DiffResult.NO_CHANGES && result.getValue().equals(text)) {
        return result;
      }
    }
    testCase.problems.add(
        EXPECTED_FILE
            + ": '"
            + where
            + "' must be metadata, compatible, unknown or incompatible, not '"
            + text
            + "'");
    return null;
  }

  private static List<String> unknownKeys(JsonNode node, Set<String> allowed) {
    List<String> unknown = new ArrayList<>();
    node.fieldNames()
        .forEachRemaining(
            key -> {
              if (!allowed.contains(key)) {
                unknown.add(key);
              }
            });
    return unknown;
  }

  private static Map<String, String> stringMap(Area area, JsonNode checklist, String key) {
    Map<String, String> result = new TreeMap<>();
    JsonNode node = checklist.path(key);
    if (node.isMissingNode()) {
      return result;
    }
    if (!node.isObject()) {
      area.problems.add(CHECKLIST_FILE + ": " + key + " must be a mapping of name to text");
      return result;
    }
    node.fields()
        .forEachRemaining(entry -> result.put(entry.getKey(), entry.getValue().asText("")));
    return result;
  }

  private static Set<String> stringSet(Case testCase, JsonNode node, String key) {
    Set<String> result = new TreeSet<>();
    if (node.isArray()) {
      node.forEach(item -> result.add(item.asText()));
    } else if (!node.isMissingNode()) {
      testCase.problems.add(EXPECTED_FILE + ": '" + key + "' must be a list");
    }
    return result;
  }

  private static JsonNode readYaml(Path file) {
    try {
      return YAML.readTree(file.toFile());
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + file + ": " + e.getMessage(), e);
    }
  }

  private static List<String> children(Path dir) {
    try (Stream<Path> children = Files.list(dir)) {
      return children
          .map(child -> child.getFileName().toString())
          .sorted()
          .collect(Collectors.toList());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static List<Path> directories(Path dir) {
    try (Stream<Path> children = Files.list(dir)) {
      return children.filter(Files::isDirectory).sorted().collect(Collectors.toList());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A folder with a checklist: one object of the specification, or one conversion. */
  static final class Area {
    final Path dir;
    final String name;
    String object = "";
    /** Every case this area should have. */
    final Set<String> rows = new TreeSet<>();
    /** The cases the schema asks for; only these can be not applicable. */
    final Set<String> required = new TreeSet<>();
    /** The cases someone added by hand, with a description. */
    final Map<String, String> extras = new TreeMap<>();
    /** Case name to the reason no case is needed. */
    final Map<String, String> skips = new TreeMap<>();
    /** Case name to a note on how the tool gets it wrong today. */
    final Map<String, String> knownFailures = new TreeMap<>();

    final Map<String, Case> cases = new TreeMap<>();
    final List<String> problems = new ArrayList<>();

    /** A conversion area holds one API in two versions; every case expects no change. */
    final boolean conversion;
    /** What the first line of every old.yaml in this area starts with. */
    final String oldFirstLine;
    /** What the first line of every new.yaml in this area starts with. */
    final String newFirstLine;

    Area(Path dir) {
      this.dir = dir;
      this.name = root().relativize(dir).toString().replace('\\', '/');
      String folder = dir.getFileName().toString();
      this.conversion = name.startsWith(CONVERSIONS + "/");
      if (conversion) {
        String[] versions = folder.split("-to-");
        this.oldFirstLine = firstLine(versions[0]);
        this.newFirstLine = firstLine(versions.length > 1 ? versions[1] : versions[0]);
        if (versions.length != 2) {
          problems.add("conversion areas are named <old version>-to-<new version>");
        }
      } else {
        this.oldFirstLine = firstLine(VERSION);
        this.newFirstLine = firstLine(VERSION);
      }
    }
  }

  /** One {@code old.yaml} / {@code new.yaml} pair with its expectation. */
  static final class Case {
    final Area area;
    final Path dir;
    /** {@code <field>/<case>}, or only the case for a conversion. */
    final String name;

    boolean changed;
    Set<String> operations = new TreeSet<>();
    Set<String> added = new TreeSet<>();
    Set<String> removed = new TreeSet<>();
    /** Phase 2: the overall verdict; null while the case only states detection. */
    DiffResult result;
    /** Phase 2: the verdict per changed operation. */
    final Map<String, DiffResult> operationResults = new TreeMap<>();

    final List<String> problems = new ArrayList<>();

    Case(Area area, Path dir, String name) {
      this.area = area;
      this.dir = dir;
      this.name = name;
    }

    boolean hasVerdict() {
      return result != null;
    }

    String id() {
      return area.name + "/" + name;
    }

    Path oldSpec() {
      return dir.resolve(OLD_FILE);
    }

    Path newSpec() {
      return dir.resolve(NEW_FILE);
    }
  }
}
