package org.openapitools.openapidiff.core.diff;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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

  /** The folders under {@code fields/} are the objects the official schema defines. */
  @Test
  void everyObjectOfTheSpecificationHasAFolder() throws IOException {
    Set<String> folders;
    try (Stream<Path> children = Files.list(DiffSuite.root().resolve(DiffSuite.FIELDS))) {
      folders =
          children
              .map(child -> child.getFileName().toString())
              .collect(Collectors.toCollection(TreeSet::new));
    }
    assertThat(folders).containsExactlyInAnyOrderElementsOf(DiffSuite.SCHEMA.objects());
  }

  /** That every field lists its standard cases is part of {@link #everyAreaLoadsCleanly()}. */
  @Test
  void everyListedCaseHasAFolderOrIsNotApplicable() {
    List<String> missing = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      for (String name : area.listed.keySet()) {
        if (!area.cases.containsKey(name) && !area.notApplicable.containsKey(name)) {
          missing.add(area.name + "/" + name);
        }
      }
    }
    assertThat(missing).as("no case folder, and not listed under not-applicable").isEmpty();
  }

  @Test
  void everyFolderIsListedAndEveryExceptionIsACase() {
    List<String> stray = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      for (String name : area.cases.keySet()) {
        if (!area.listed.containsKey(name)) {
          stray.add(area.name + "/" + name + ": not listed under cases");
        }
        if (area.notApplicable.containsKey(name)) {
          stray.add(area.name + "/" + name + ": has a folder and is also not-applicable");
        }
      }
      area.notApplicable.forEach(
          (name, reason) -> {
            if (!"".equals(area.listed.get(name))) {
              stray.add(area.name + "/" + name + ": not-applicable is only for standard cases");
            }
            if (reason.isEmpty()) {
              stray.add(area.name + "/" + name + ": not-applicable needs a reason");
            }
          });
      area.skipped.forEach(
          (name, reason) -> {
            if (!area.cases.containsKey(name)) {
              stray.add(area.name + "/" + name + ": skipped, but has no case folder");
            }
            if (DiffSuite.SKIP_LABELS.stream().noneMatch(label -> reason.matches(label + ": .+"))) {
              stray.add(
                  area.name
                      + "/"
                      + name
                      + ": write a label and the reason, the labels are "
                      + DiffSuite.SKIP_LABELS);
            }
          });
    }
    assertThat(stray).isEmpty();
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
