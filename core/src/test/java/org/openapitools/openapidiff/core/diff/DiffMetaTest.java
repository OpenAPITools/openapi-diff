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

  @Test
  void theSuiteHoldsOnlyFieldsAndConversions() throws IOException {
    List<String> folders;
    try (Stream<Path> children = Files.list(DiffSuite.root())) {
      folders =
          children
              .filter(Files::isDirectory)
              .map(dir -> dir.getFileName().toString())
              .sorted()
              .collect(Collectors.toList());
    }
    assertThat(folders).containsExactly(DiffSuite.CONVERSIONS, DiffSuite.FIELDS);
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

  // ---- checks against the official OpenAPI 3.1 schema ----

  private static final OasSchema SCHEMA = OasSchema.load();

  private static List<Area> fieldAreas() {
    return DiffSuite.areas().stream().filter(area -> area.fields).collect(Collectors.toList());
  }

  /** Shape of a field in the schema to the standard checks that fit it. */
  private static List<List<String>> fitting(String shape) {
    List<String> list = Arrays.asList("added", "removed", "item-added", "item-removed");
    List<String> value = Arrays.asList("added", "removed", "changed");
    switch (shape) {
      case "boolean":
        return Collections.singletonList(Arrays.asList("set", "unset"));
      case "array":
        return Collections.singletonList(list);
      case "array of schemas":
        return Collections.singletonList(
            Arrays.asList("added", "removed", "item-added", "item-removed", "item-changed"));
      case "map of schemas":
        return Collections.singletonList(
            Arrays.asList("added", "removed", "entry-added", "entry-removed", "entry-changed"));
      case "schema":
      case "extension":
        return Collections.singletonList(value);
      case "map":
        return Collections.singletonList(
            Arrays.asList("added", "removed", "entry-added", "entry-removed"));
      case "object":
        return Collections.singletonList(Arrays.asList("added", "removed"));
      case "scalar or array":
        return Arrays.asList(value, list);
      default:
        return Arrays.asList(value, Arrays.asList("added", "removed", "increased", "decreased"));
    }
  }

  @Test
  void everyObjectOfTheSpecificationIsCoveredByAnArea() {
    List<String> problems = new ArrayList<>();
    Set<String> uncovered = new TreeSet<>(SCHEMA.objects());
    for (Area area : fieldAreas()) {
      if (area.covers.isEmpty()) {
        problems.add(area.name + ": 'covers' is required");
      }
      for (String object : area.covers) {
        if (!SCHEMA.objects().contains(object)) {
          problems.add(area.name + ": covers unknown object " + object);
        }
      }
      uncovered.removeAll(area.covers);
    }
    uncovered.forEach(object -> problems.add("no area covers " + object));
    assertThat(problems).isEmpty();
  }

  /** Folders that cannot be named after a field: the name is free, or there is no single place. */
  private static final List<String> NOT_NAMED_AFTER_A_FIELD =
      Arrays.asList(
          "fields/openapi",
          "fields/reference",
          "fields/paths/path-item",
          "fields/paths/path-item/operation",
          "fields/paths/path-item/operation/responses/response",
          "fields/components/securitySchemes/flows/flow");

  /** The Schema Object is split by kind of keyword, so its folder has areas but no checklist. */
  private static final String SCHEMAS =
      "fields/paths/path-item/operation/requestBody/content/schema";

  /** The folders follow an OpenAPI document: each is named after a field of the object above it. */
  @Test
  void everyFieldFolderIsNamedAfterItsPlaceInADocument() {
    Map<String, List<String>> covers = new TreeMap<>();
    fieldAreas().forEach(area -> covers.put(area.name, area.covers));
    covers.put(DiffSuite.FIELDS, Collections.singletonList(OasSchema.ROOT));
    covers.put(SCHEMAS, Collections.singletonList("schema"));

    List<String> problems = new ArrayList<>();
    for (Area area : fieldAreas()) {
      String parent = area.name.substring(0, area.name.lastIndexOf('/'));
      String folder = area.name.substring(parent.length() + 1);
      if (NOT_NAMED_AFTER_A_FIELD.contains(area.name)
          || (parent.equals(SCHEMAS) && area.covers.contains("schema"))) {
        continue;
      }
      List<String> objects = covers.getOrDefault(parent, Collections.emptyList());
      if (objects.stream().noneMatch(object -> SCHEMA.fields(object).containsKey(folder))) {
        problems.add(area.name + ": '" + folder + "' is not a field of " + objects);
      }
    }
    assertThat(problems).isEmpty();
  }

  @Test
  void everyFieldOfTheSpecificationIsInAChecklist() {
    List<String> missing = new ArrayList<>();
    for (String object : SCHEMA.objects()) {
      Set<String> fields = new TreeSet<>(SCHEMA.fields(object).keySet());
      fields.addAll(SCHEMA.patterns(object));
      for (Area area : fieldAreas()) {
        if (area.covers.contains(object)) {
          fields.removeAll(area.fieldChecks.keySet());
        }
      }
      fields.forEach(field -> missing.add(object + "." + field));
    }
    assertThat(missing).as("fields the specification defines but no checklist lists").isEmpty();
  }

  @Test
  void everyChecklistFieldExistsInTheSpecificationAndItsChecksFitItsType() {
    List<String> problems = new ArrayList<>();
    for (Area area : fieldAreas()) {
      Map<String, String> shapes = new TreeMap<>();
      Set<String> patterns = new TreeSet<>();
      for (String object : area.covers) {
        shapes.putAll(SCHEMA.fields(object));
        patterns.addAll(SCHEMA.patterns(object));
      }
      for (DiffSuite.Field field : area.fieldChecks.values()) {
        String where = area.name + ": field '" + field.name + "'";
        boolean extension = "^x-".equals(field.name) && patterns.contains(field.name);
        if (!extension && (patterns.contains(field.name) || "$ref".equals(field.name))) {
          continue;
        }
        String shape = extension ? "extension" : shapes.get(field.name);
        if (shape == null) {
          problems.add(where + " is not a field of " + area.covers);
        } else if ((field.coveredBy == null || extension)
            && !fitting(shape).contains(field.standard)) {
          problems.add(
              where
                  + " ("
                  + shape
                  + "): standard-checks must be one of "
                  + fitting(shape)
                  + ", not "
                  + field.standard);
        }
      }
    }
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
   * Field cases are written in OpenAPI 3.1. Under {@code conversions/<old>-to-<new>/} a case is one
   * API written in two versions and expects no change.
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
