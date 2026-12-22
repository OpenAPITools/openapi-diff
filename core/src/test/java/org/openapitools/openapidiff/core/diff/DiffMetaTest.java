package org.openapitools.openapidiff.core.diff;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.diff.DiffSuite.Area;

/** Keeps the checklists, the case folders and the official schema in step. */
class DiffMetaTest {

  private static Set<String> listFile(String name) throws IOException {
    return Files.readAllLines(DiffSuite.root().resolve(name), StandardCharsets.UTF_8).stream()
        .map(String::trim)
        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
        .collect(Collectors.toCollection(TreeSet::new));
  }

  @Test
  void theSuiteHoldsOnlyFieldsLocationsAndConversions() throws IOException {
    List<String> folders;
    try (Stream<Path> children = Files.list(DiffSuite.root())) {
      folders =
          children
              .filter(Files::isDirectory)
              .map(dir -> dir.getFileName().toString())
              .sorted()
              .collect(Collectors.toList());
    }
    assertThat(folders)
        .containsExactly(DiffSuite.CONVERSIONS, DiffSuite.FIELDS, DiffSuite.LOCATIONS);
  }

  @Test
  void everyFieldAreaSitsInAKnownGroup() {
    List<String> stray = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      String group = area.dir.getParent().getFileName().toString();
      if (area.fields && !DiffSuite.GROUPS.contains(group)) {
        stray.add(area.name);
      }
    }
    assertThat(stray).as("areas outside " + DiffSuite.GROUPS).isEmpty();
  }

  @Test
  void everyAreaLoadsCleanly() {
    List<String> problems = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      area.problems.forEach(problem -> problems.add(area.name + ": " + problem));
      area.cases
          .values()
          .forEach(c -> c.problems.forEach(problem -> problems.add(c.id() + ": " + problem)));
    }
    assertThat(problems).isEmpty();
  }

  @Test
  void everyChecklistRowHasACaseOrIsSkipped() {
    List<String> missing = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      for (String row : area.rows.keySet()) {
        if (!area.cases.containsKey(row) && !area.skips.containsKey(row)) {
          missing.add(area.name + "/" + row + "  (" + area.rows.get(row) + ")");
        }
      }
    }
    assertThat(missing).as("checklist rows without a case folder or a skip reason").isEmpty();
  }

  @Test
  void everyCaseSkipAndKnownFailureMatchesAChecklistRow() {
    List<String> stray = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      for (String name : area.cases.keySet()) {
        if (!area.rows.containsKey(name)) {
          stray.add(area.name + "/" + name + ": case folder is not a checklist row");
        }
        if (area.skips.containsKey(name)) {
          stray.add(area.name + "/" + name + ": has a case and is also skipped");
        }
      }
      for (String name : area.skips.keySet()) {
        if (!area.standardRows.contains(name)) {
          stray.add(area.name + "/" + name + ": not-applicable is not a standard check of a field");
        }
      }
      for (String name : area.knownFailures.keySet()) {
        if (!area.cases.containsKey(name)) {
          stray.add(area.name + "/" + name + ": known failure has no case folder");
        }
      }
    }
    assertThat(stray).isEmpty();
  }

  // ---- checks against the official OpenAPI schema, for versions that have one bundled ----

  /** Definitions that describe no object of their own: wrappers and either-or helpers. */
  private static final Set<String> HELPER_DEFINITIONS =
      new TreeSet<>(
          Arrays.asList(
              "ExampleXORExamples",
              "ParameterLocation",
              "Reference",
              "SchemaXORContent",
              "SecurityScheme"));

  /** Shape of a field in the schema to the standard checks that fit it. */
  private static List<List<String>> fitting(String shape) {
    switch (shape) {
      case "boolean":
        return Collections.singletonList(Arrays.asList("set", "unset"));
      case "array":
        return Collections.singletonList(
            Arrays.asList("added", "removed", "item-added", "item-removed"));
      case "map":
        return Collections.singletonList(
            Arrays.asList("added", "removed", "entry-added", "entry-removed"));
      case "object":
        return Collections.singletonList(Arrays.asList("added", "removed"));
      default:
        return Arrays.asList(
            Arrays.asList("added", "removed", "changed"),
            Arrays.asList("added", "removed", "increased", "decreased"));
    }
  }

  /** Field areas of versions with a bundled schema, by version. */
  private static Map<String, List<Area>> schemaCheckedAreas() {
    Map<String, List<Area>> byVersion = new TreeMap<>();
    for (Area area : DiffSuite.areas()) {
      if (area.fields && OasSchema.forVersion(area.version) != null) {
        byVersion.computeIfAbsent(area.version, version -> new ArrayList<>()).add(area);
      }
    }
    return byVersion;
  }

  @Test
  void everyObjectOfTheSpecificationIsCoveredByAnArea() {
    List<String> problems = new ArrayList<>();
    schemaCheckedAreas()
        .forEach(
            (version, areas) -> {
              OasSchema schema = OasSchema.forVersion(version);
              Set<String> uncovered = new TreeSet<>(schema.definitions());
              uncovered.removeAll(HELPER_DEFINITIONS);
              for (Area area : areas) {
                if (area.covers.isEmpty()) {
                  problems.add(area.name + ": 'covers' is required");
                }
                for (String definition : area.covers) {
                  if (!schema.has(definition)) {
                    problems.add(area.name + ": covers unknown definition " + definition);
                  }
                }
                uncovered.removeAll(area.covers);
              }
              uncovered.forEach(d -> problems.add(version + ": no area covers " + d));
            });
    assertThat(problems).isEmpty();
  }

  @Test
  void everyFieldOfTheSpecificationIsInAChecklist() {
    List<String> missing = new ArrayList<>();
    schemaCheckedAreas()
        .forEach(
            (version, areas) -> {
              OasSchema schema = OasSchema.forVersion(version);
              for (String definition : schema.definitions()) {
                Set<String> expected = new TreeSet<>(schema.properties(definition).keySet());
                expected.addAll(schema.patterns(definition));
                List<String> covering = new ArrayList<>();
                for (Area area : areas) {
                  if (area.covers.contains(definition)) {
                    covering.add(area.name);
                    expected.removeAll(area.fieldChecks.keySet());
                  }
                }
                if (!covering.isEmpty()) {
                  expected.forEach(
                      f -> missing.add(definition + "." + f + " is in none of " + covering));
                }
              }
            });
    assertThat(missing).as("fields the specification defines but no checklist lists").isEmpty();
  }

  @Test
  void everyChecklistFieldExistsInTheSpecificationAndItsChecksFitItsType() {
    List<String> problems = new ArrayList<>();
    schemaCheckedAreas()
        .forEach(
            (version, areas) -> {
              OasSchema schema = OasSchema.forVersion(version);
              for (Area area : areas) {
                Map<String, String> properties = new TreeMap<>();
                Set<String> patterns = new TreeSet<>();
                for (String definition : area.covers) {
                  properties.putAll(schema.properties(definition));
                  patterns.addAll(schema.patterns(definition));
                }
                for (DiffSuite.Field field : area.fieldChecks.values()) {
                  String where = area.name + ": field '" + field.name + "'";
                  if (patterns.contains(field.name) || "$ref".equals(field.name)) {
                    continue;
                  }
                  String shape = properties.get(field.name);
                  if (shape == null) {
                    problems.add(where + " is not a field of " + area.covers);
                  } else if (field.coveredBy == null && !fitting(shape).contains(field.standard)) {
                    problems.add(
                        where
                            + " is a "
                            + shape
                            + ": standard-checks must be one of "
                            + fitting(shape)
                            + ", not "
                            + field.standard);
                  }
                }
              }
            });
    assertThat(problems).isEmpty();
  }

  @Test
  void coveredByPointsAtAnExistingArea() {
    Set<String> names =
        DiffSuite.areas().stream()
            .map(area -> area.name)
            .collect(Collectors.toCollection(TreeSet::new));
    List<String> problems = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      for (DiffSuite.Field field : area.fieldChecks.values()) {
        if (field.coveredBy != null && !names.contains(field.coveredBy)) {
          problems.add(area.name + ": field '" + field.name + "' is covered-by " + field.coveredBy);
        }
      }
    }
    assertThat(problems).as("covered-by must name an area").isEmpty();
  }

  /**
   * The path says which versions the files are in. Under {@code fields/<version>/} and {@code
   * locations/<version>/} both files are in that version. Under {@code conversions/<old>-to-<new>/}
   * a case is one API written in two versions and expects no change.
   */
  @Test
  void everyCaseIsWrittenInTheVersionsOfItsArea() throws IOException {
    List<String> problems = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      boolean conversion = area.conversion;
      String[] versions = {area.oldFirstLine, area.newFirstLine};
      for (DiffSuite.Case c : area.cases.values()) {
        if (!c.problems.isEmpty()) {
          continue;
        }
        if (conversion && c.changed) {
          problems.add(c.id() + ": a conversion case must expect changed: false");
        }
        if (!firstLine(c.oldSpec()).startsWith(versions[0])) {
          problems.add(c.id() + ": old.yaml must start with '" + versions[0] + "'");
        }
        if (!firstLine(c.newSpec()).startsWith(versions[1])) {
          problems.add(c.id() + ": new.yaml must start with '" + versions[1] + "'");
        }
      }
    }
    assertThat(problems).isEmpty();
  }

  private static String firstLine(Path file) throws IOException {
    return Files.readAllLines(file, StandardCharsets.UTF_8).get(0);
  }

  /** Once an area states verdicts, every case in it that expects a change must state one. */
  @Test
  void areasWithVerdictsStateThemForEveryChangedCase() {
    List<String> missing = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      if (area.cases.values().stream().noneMatch(c -> c.hasVerdict())) {
        continue;
      }
      area.cases.values().stream()
          .filter(c -> c.changed && !c.hasVerdict() && c.problems.isEmpty())
          .forEach(c -> missing.add(c.id()));
    }
    assertThat(missing).as("changed cases without 'result' in expected.yaml").isEmpty();
  }
}
