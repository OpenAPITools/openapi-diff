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
import java.util.Collections;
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

  /** What we plan to do about a skipped case; its reason starts with one of these. */
  static final List<String> SKIP_LABELS = Arrays.asList("not covered yet", "bug", "won't cover");

  static final OasSchema SCHEMA = OasSchema.load();

  private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
  private static final Set<String> CHECKLIST_KEYS =
      new TreeSet<>(Arrays.asList("title", "reference", "cases", "not-applicable", "skipped"));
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

  /**
   * The standard cases of a field, by the kind of value the schema says it holds. A single value
   * has two possible lists, because the schema does not say whether a number is a limit.
   */
  static List<List<String>> standardCases(String shape) {
    switch (shape) {
      case "boolean":
        return lists("set unset");
      case "object":
        return lists("added removed");
      case "array":
        return lists("added removed item-added item-removed");
      case "array of schemas":
        return lists("added removed item-added item-removed item-changed");
      case "map":
        return lists("added removed entry-added entry-removed");
      case "map of schemas":
        return lists("added removed entry-added entry-removed entry-changed");
      case "scalar":
        return lists("added removed changed", "added removed increased decreased");
      default:
        return lists("added removed changed");
    }
  }

  private static List<List<String>> lists(String... lists) {
    return Arrays.stream(lists)
        .map(list -> Arrays.asList(list.split(" ")))
        .collect(Collectors.toList());
  }

  /** The first line a document of the given version must start with. */
  private static String firstLine(String version) {
    return "2.0".equals(version) ? "swagger: \"2.0\"" : "openapi: " + version + ".";
  }

  private static Area loadObject(Path dir) {
    Area area = new Area(dir);
    JsonNode checklist = readChecklist(area);
    Map<String, String> fields = SCHEMA.fields(dir.getFileName().toString());

    byField(area, checklist, "cases")
        .forEach(
            (field, cases) -> {
              if (!isFieldFolder(fields, field)) {
                area.problems.add("cases: " + field + " is not a field of this object");
              }
              cases.forEach((name, description) -> area.list(field + "/" + name, description));
              checkStandardCases(area, field, fields.get(field), cases);
            });
    fields.keySet().stream()
        .filter(field -> !checklist.path("cases").has(field))
        .forEach(field -> checkStandardCases(area, field, fields.get(field), new TreeMap<>()));

    byField(area, checklist, "not-applicable")
        .forEach(
            (field, cases) ->
                cases.forEach((n, why) -> area.notApplicable.put(field + "/" + n, why)));
    byField(area, checklist, "skipped")
        .forEach(
            (field, cases) -> cases.forEach((n, why) -> area.skipped.put(field + "/" + n, why)));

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

  /** The cases without a description must be the standard ones; all others need a description. */
  private static void checkStandardCases(
      Area area, String field, String shape, Map<String, String> cases) {
    List<List<String>> standard =
        shape == null ? Collections.singletonList(new ArrayList<>()) : standardCases(shape);
    Set<String> plain =
        cases.keySet().stream()
            .filter(name -> cases.get(name).isEmpty())
            .collect(Collectors.toCollection(TreeSet::new));
    if (standard.stream().noneMatch(list -> plain.equals(new TreeSet<>(list)))) {
      area.problems.add(
          "cases: the standard cases of "
              + field
              + (shape == null ? "" : " (" + shape + ")")
              + " are "
              + standard.stream().map(Object::toString).collect(Collectors.joining(" or "))
              + ", but the cases without a description are "
              + plain);
    }
  }

  private static boolean isFieldFolder(Map<String, String> fields, String name) {
    return fields.containsKey(name) || name.equals(REF) || name.equals(OTHER);
  }

  private static Area loadConversion(Path dir) {
    Area area = new Area(dir);
    JsonNode checklist = readChecklist(area);
    if (checklist.has("not-applicable")) {
      area.problems.add("not-applicable: a conversion only lists the cases it has");
    }
    texts(area, checklist.path("cases"), "cases")
        .forEach(
            (name, description) -> {
              if (description.isEmpty()) {
                area.problems.add("cases: " + name + " needs a description");
              }
              area.list(name, description);
            });
    area.skipped.putAll(texts(area, checklist.path("skipped"), "skipped"));
    for (Path caseDir : directories(dir)) {
      String name = caseDir.getFileName().toString();
      area.cases.put(name, loadCase(area, caseDir, name));
    }
    return area;
  }

  /** Reads what both kinds of checklist share, and returns the rest for the caller to read. */
  private static JsonNode readChecklist(Area area) {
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
    unknownKeys(node, CHECKLIST_KEYS)
        .forEach(key -> area.problems.add(CHECKLIST_FILE + ": unknown key '" + key + "'"));
    area.object = node.path("title").asText("");
    if (area.object.isEmpty()) {
      area.problems.add(CHECKLIST_FILE + ": 'title' is required");
    }
    return node;
  }

  /** Reads one section: field, then a list of cases. */
  private static Map<String, Map<String, String>> byField(
      Area area, JsonNode checklist, String section) {
    Map<String, Map<String, String>> result = new TreeMap<>();
    JsonNode node = checklist.path(section);
    if (!node.isMissingNode() && !node.isObject()) {
      area.problems.add(section + " must name the field, then list its cases");
    }
    node.fields()
        .forEachRemaining(
            field ->
                result.put(
                    field.getKey(),
                    texts(area, field.getValue(), section + ": " + field.getKey())));
    return result;
  }

  /** Reads {@code - case} or {@code - case: text}; the text is empty when there is none. */
  private static Map<String, String> texts(Area area, JsonNode list, String where) {
    Map<String, String> result = new TreeMap<>();
    if (list.isMissingNode()) {
      return result;
    }
    if (!list.isArray()) {
      area.problems.add(where + " must be a list");
      return result;
    }
    for (JsonNode item : list) {
      String name;
      String text = "";
      if (item.isTextual()) {
        name = item.asText();
      } else if (item.isObject() && item.size() == 1 && item.elements().next().isTextual()) {
        name = item.fieldNames().next();
        text = item.path(name).asText().trim();
      } else {
        area.problems.add(where + ": write '- case' or '- case: text', not " + item);
        continue;
      }
      if (result.put(name, text) != null) {
        area.problems.add(where + ": " + name + " is listed twice");
      }
    }
    return result;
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
    /** Every case the checklist lists. */
    final Set<String> listed = new TreeSet<>();
    /** The listed cases without a description. */
    final Set<String> standard = new TreeSet<>();
    /** Case name to the reason no case is needed. */
    final Map<String, String> notApplicable = new TreeMap<>();
    /** Case name to its label and the reason, see {@link DiffSuite#SKIP_LABELS}. */
    final Map<String, String> skipped = new TreeMap<>();

    final Map<String, Case> cases = new TreeMap<>();
    final List<String> problems = new ArrayList<>();

    /** A conversion area holds one API in two versions; every case expects no change. */
    final boolean conversion;
    /** What the first line of every old.yaml in this area starts with. */
    final String oldFirstLine;
    /** What the first line of every new.yaml in this area starts with. */
    final String newFirstLine;

    private void list(String name, String description) {
      listed.add(name);
      if (description.isEmpty()) {
        standard.add(name);
      }
    }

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
