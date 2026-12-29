package org.openapitools.openapidiff.core.diff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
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
  static final String KNOWN_FAILURES_FILE = "known-failures.yaml";
  static final String OLD_FILE = "old.yaml";
  static final String NEW_FILE = "new.yaml";
  static final String EXPECTED_FILE = "expected.yaml";

  private static final List<String> CASE_FILES = Arrays.asList(OLD_FILE, NEW_FILE, EXPECTED_FILE);

  /** The standard checks of a field: its list must be exactly one of these. */
  static final List<List<String>> STANDARD_CHECKS =
      Collections.unmodifiableList(
          Arrays.asList(
              Arrays.asList("added", "removed"),
              Arrays.asList("added", "removed", "changed"),
              Arrays.asList("added", "removed", "increased", "decreased"),
              Arrays.asList("set", "unset"),
              Arrays.asList("added", "removed", "item-added", "item-removed"),
              Arrays.asList("added", "removed", "item-added", "item-removed", "item-changed"),
              Arrays.asList("added", "removed", "entry-added", "entry-removed"),
              Arrays.asList("added", "removed", "entry-added", "entry-removed", "entry-changed")));

  private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
  private static final Set<String> CHECKLIST_KEYS =
      new TreeSet<>(
          Arrays.asList(
              "covers",
              "title",
              "reference",
              "fields",
              "checks",
              "not-applicable",
              "known-failures"));
  private static final Set<String> FIELD_KEYS =
      new TreeSet<>(Arrays.asList("standard-checks", "extra-checks", "covered-by", "case-prefix"));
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

  /**
   * One object per area, one edit per case. The folders are nested like an OpenAPI document: {@code
   * fields/info/contact/<case>}.
   */
  static final String FIELDS = "fields";

  /** Folder for conversion cases: {@code conversions/<old>-to-<new>/<case>}. */
  static final String CONVERSIONS = "conversions";

  static List<Area> areas() {
    List<Path> dirs = new ArrayList<>();
    directories(root().resolve(FIELDS)).forEach(dir -> collectAreas(dir, dirs));
    dirs.addAll(directories(root().resolve(CONVERSIONS)));
    return dirs.stream().map(DiffSuite::loadArea).collect(Collectors.toList());
  }

  /** Adds {@code dir} if it is an area, and every area below it. */
  private static void collectAreas(Path dir, List<Path> areas) {
    List<Path> children = directories(dir);
    // a folder without a checklist may only group areas, as components/schemas does
    if (Files.isRegularFile(dir.resolve(CHECKLIST_FILE))
        || children.isEmpty()
        || children.stream().anyMatch(DiffSuite::isCase)) {
      areas.add(dir);
    }
    children.stream().filter(child -> !isCase(child)).forEach(child -> collectAreas(child, areas));
  }

  /** A case folder holds only files, and no checklist; any other folder is an area or a group. */
  private static boolean isCase(Path dir) {
    return directories(dir).isEmpty() && !Files.isRegularFile(dir.resolve(CHECKLIST_FILE));
  }

  /** The first line a document of the given version must start with. */
  private static String firstLine(String version) {
    return "2.0".equals(version) ? "swagger: \"2.0\"" : "openapi: " + version + ".";
  }

  /** {@code maxLength} to {@code max-length}, {@code $ref} to {@code ref}. */
  static String kebab(String field) {
    String cleaned = field.replace("$", "");
    StringBuilder out = new StringBuilder();
    for (char c : cleaned.toCharArray()) {
      if (Character.isUpperCase(c)) {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '-') {
          out.append('-');
        }
        out.append(Character.toLowerCase(c));
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }

  private static Area loadArea(Path dir) {
    Area area = new Area(dir);
    Path checklist = dir.resolve(CHECKLIST_FILE);
    if (!Files.isRegularFile(checklist)) {
      area.problems.add("missing " + CHECKLIST_FILE);
    } else {
      loadChecklist(area, readYaml(checklist));
    }
    if (Files.isRegularFile(dir.resolve(KNOWN_FAILURES_FILE))) {
      area.problems.add(
          KNOWN_FAILURES_FILE + " belongs in " + CHECKLIST_FILE + " as known-failures");
    }
    for (Path caseDir : directories(dir)) {
      if (isCase(caseDir)) {
        area.cases.put(caseDir.getFileName().toString(), loadCase(area, caseDir));
      }
    }
    return area;
  }

  private static void loadChecklist(Area area, JsonNode node) {
    if (node == null || !node.isObject()) {
      area.problems.add(CHECKLIST_FILE + " must be a mapping");
      return;
    }
    unknownKeys(node, CHECKLIST_KEYS)
        .forEach(key -> area.problems.add(CHECKLIST_FILE + ": unknown key '" + key + "'"));
    area.object = node.path("title").asText("");
    if (area.object.isEmpty()) {
      area.problems.add(CHECKLIST_FILE + ": 'title' is required");
    }
    node.path("covers").forEach(definition -> area.covers.add(definition.asText()));
    Iterator<Map.Entry<String, JsonNode>> fields = node.path("fields").fields();
    while (fields.hasNext()) {
      Map.Entry<String, JsonNode> field = fields.next();
      loadField(area, field.getKey(), field.getValue());
    }
    stringMap(area, node.path("checks"), CHECKLIST_FILE + " checks")
        .forEach((name, description) -> addRow(area, name, description));
    area.skips.putAll(
        stringMap(area, node.path("not-applicable"), CHECKLIST_FILE + " not-applicable"));
    area.knownFailures.putAll(
        stringMap(area, node.path("known-failures"), CHECKLIST_FILE + " known-failures"));
  }

  private static void loadField(Area area, String name, JsonNode node) {
    String where = CHECKLIST_FILE + ": field '" + name + "'";
    Field field = new Field(name);
    area.fieldChecks.put(name, field);
    if (!node.isObject()) {
      area.problems.add(where + " must be a mapping");
      return;
    }
    unknownKeys(node, FIELD_KEYS)
        .forEach(key -> area.problems.add(where + ": unknown key '" + key + "'"));
    field.coveredBy = node.path("covered-by").asText(null);
    if (field.coveredBy != null) {
      if (node.size() > 1) {
        area.problems.add(where + ": covered-by stands alone");
      }
      return;
    }
    String prefix = node.path("case-prefix").asText(kebab(name));
    if (!prefix.matches("[a-z0-9]+(-[a-z0-9]+)*")) {
      area.problems.add(where + " needs a case-prefix: its name cannot start a folder name");
      return;
    }
    node.path("standard-checks").forEach(check -> field.standard.add(check.asText()));
    if (!field.standard.isEmpty() && !STANDARD_CHECKS.contains(field.standard)) {
      area.problems.add(
          where + ": standard-checks " + field.standard + " is not one of " + STANDARD_CHECKS);
    }
    for (String check : field.standard) {
      addRow(area, prefix + "-" + check, name + " " + check);
      area.standardRows.add(prefix + "-" + check);
    }
    stringMap(area, node.path("extra-checks"), where + " extra-checks")
        .forEach((check, description) -> addRow(area, prefix + "-" + check, description));
    if (field.standard.isEmpty() && !node.has("extra-checks")) {
      area.problems.add(where + " has no checks and no covered-by");
    }
  }

  private static void addRow(Area area, String name, String description) {
    if (area.rows.put(name, description) != null) {
      area.problems.add(CHECKLIST_FILE + ": row '" + name + "' is defined twice");
    }
  }

  private static Case loadCase(Area area, Path dir) {
    Case testCase = new Case(area, dir);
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

  private static Map<String, String> stringMap(Area area, JsonNode node, String where) {
    Map<String, String> result = new TreeMap<>();
    if (node == null || node.isMissingNode() || node.isNull()) {
      return result;
    }
    if (!node.isObject()) {
      area.problems.add(where + " must be a mapping of name to text");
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

  /** One folder under {@code diff/}: normally one OpenAPI specification object. */
  static final class Area {
    final Path dir;
    final String name;
    String object = "";
    /** Case name to description, for every edit the checklist requires. */
    final Map<String, String> rows = new TreeMap<>();
    /** Case name to the reason no case is needed. */
    final Map<String, String> skips = new TreeMap<>();
    /** Case name to a note on how the tool gets it wrong today. */
    final Map<String, String> knownFailures = new TreeMap<>();

    final Map<String, Case> cases = new TreeMap<>();
    final List<String> problems = new ArrayList<>();

    /** The objects this area covers, named as in the official schema; empty when it covers none. */
    final List<String> covers = new ArrayList<>();
    /** Field name, as the schema writes it, to what the checklist says about it. */
    final Map<String, Field> fieldChecks = new LinkedHashMap<>();
    /** The rows that come from standard checks; only these can be not applicable. */
    final Set<String> standardRows = new TreeSet<>();
    /** A conversion area holds one API in two versions; every case expects no change. */
    final boolean conversion;
    /** A field area covers one specification object. */
    final boolean fields;
    /** What the first line of every old.yaml in this area starts with. */
    final String oldFirstLine;
    /** What the first line of every new.yaml in this area starts with. */
    final String newFirstLine;

    Area(Path dir) {
      this.dir = dir;
      this.name = root().relativize(dir).toString().replace('\\', '/');
      String folder = dir.getFileName().toString();
      this.conversion = name.startsWith(CONVERSIONS + "/");
      this.fields = name.startsWith(FIELDS + "/");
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

  /** What a checklist says about one field of an object. */
  static final class Field {
    final String name;
    /** Exactly one of {@link #STANDARD_CHECKS}, or empty. */
    final List<String> standard = new ArrayList<>();
    /** The area that tests this field instead, when it is not tested here. */
    String coveredBy;

    Field(String name) {
      this.name = name;
    }
  }

  /** One {@code old.yaml} / {@code new.yaml} pair with its expectation. */
  static final class Case {
    final Area area;
    final Path dir;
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

    Case(Area area, Path dir) {
      this.area = area;
      this.dir = dir;
      this.name = dir.getFileName().toString();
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
