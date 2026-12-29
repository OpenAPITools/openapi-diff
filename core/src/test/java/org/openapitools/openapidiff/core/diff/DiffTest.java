package org.openapitools.openapidiff.core.diff;

import static org.junit.jupiter.api.DynamicContainer.dynamicContainer;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.openapitools.openapidiff.core.OpenApiCompare;
import org.openapitools.openapidiff.core.diff.DiffSuite.Area;
import org.openapitools.openapidiff.core.diff.DiffSuite.Case;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;
import org.openapitools.openapidiff.core.model.DiffResult;
import org.openapitools.openapidiff.core.model.Endpoint;
import org.opentest4j.AssertionFailedError;
import org.opentest4j.TestAbortedException;

/**
 * The single runner for diff behaviour: spec files in, the tool's own result out.
 *
 * <p>Phase 1 (detection): every case states whether the tool must report a difference, and which
 * operations and endpoints it must report it on. Verdicts (compatible or not) are phase 2.
 *
 * <p>Run a subset with {@code -Ddiff=parameter/required/} (part of the case folder).
 */
class DiffTest {

  private static final String FILTER = System.getProperty("diff", "");
  private static final Map<String, Outcome> OUTCOMES = new TreeMap<>();

  @TestFactory
  List<DynamicNode> cases() {
    List<DynamicNode> containers = new ArrayList<>();
    for (Area area : DiffSuite.areas()) {
      List<DynamicTest> tests =
          area.cases.values().stream()
              .filter(testCase -> testCase.id().contains(FILTER))
              .map(testCase -> dynamicTest(testCase.name, () -> run(testCase)))
              .collect(Collectors.toList());
      if (!tests.isEmpty()) {
        containers.add(dynamicContainer(area.name, tests));
      }
    }
    return containers;
  }

  @AfterAll
  static void writeReport() throws IOException {
    if (FILTER.isEmpty()) {
      DiffReport.write(DiffSuite.areas(), OUTCOMES);
    }
  }

  private static void run(Case testCase) {
    Outcome outcome = check(testCase);
    String skipReason = outcome.skipReason;
    List<String> failures = outcome.failures;
    synchronized (OUTCOMES) {
      OUTCOMES.put(testCase.id(), outcome);
    }
    System.out.println(line(testCase, outcome));
    if (skipReason != null) {
      if (failures.isEmpty()) {
        throw new AssertionFailedError(
            testCase.id()
                + " passes now: remove it from skipped in "
                + testCase.area.name
                + "/"
                + DiffSuite.CHECKLIST_FILE);
      }
      throw new TestAbortedException("skipped, " + skipReason);
    }
    if (!failures.isEmpty()) {
      throw new AssertionFailedError(testCase.id() + "\n  - " + String.join("\n  - ", failures));
    }
  }

  /** One console line per case, so a Maven run shows each case and not only the class total. */
  private static String line(Case testCase, Outcome outcome) {
    if (outcome.skipReason == null) {
      return (outcome.passed() ? "  PASS   " : "  FAIL   ") + testCase.id();
    }
    if (outcome.passed()) {
      return "  FAIL   " + testCase.id() + "  (skipped, but passes now)";
    }
    return "  SKIP   " + testCase.id() + "  (" + outcome.skipReason + ")";
  }

  private static Outcome check(Case testCase) {
    Outcome outcome = new Outcome(testCase.area.skipped.get(testCase.name));
    try {
      outcome.failures.addAll(testCase.problems);
      if (outcome.passed()) {
        outcome.failures.addAll(parseMessages(testCase.oldSpec()));
        outcome.failures.addAll(parseMessages(testCase.newSpec()));
      }
      if (outcome.passed()
          && Arrays.equals(
              Files.readAllBytes(testCase.oldSpec()), Files.readAllBytes(testCase.newSpec()))) {
        outcome.failures.add("old.yaml and new.yaml are identical");
      }
      if (outcome.passed()) {
        selfCheck(testCase.oldSpec(), outcome.failures);
        selfCheck(testCase.newSpec(), outcome.failures);
        outcome.answer = new Answer(compare(testCase.oldSpec(), testCase.newSpec()));
      }
    } catch (Exception | StackOverflowError e) {
      outcome.failures.add("the tool threw " + e);
    }
    outcome.messages.addAll(outcome.failures);
    if (outcome.answer != null) {
      checkAnswer(testCase, outcome.answer, outcome.failures);
    }
    return outcome;
  }

  /**
   * Verdicts, with the default configuration, are only compared once the change itself is right.
   */
  private static void checkAnswer(Case testCase, Answer answer, List<String> failures) {
    expect(failures, "changed", testCase.changed, answer.changed);
    expect(failures, "operations", testCase.operations, answer.operations.keySet());
    expect(failures, "added", testCase.added, answer.added);
    expect(failures, "removed", testCase.removed, answer.removed);
    if (failures.isEmpty() && testCase.hasVerdict()) {
      expect(failures, "result", testCase.result, answer.result);
      expect(failures, "operation verdicts", testCase.operationResults, answer.operations);
    }
  }

  /** A spec compared with itself must never report a difference. */
  private static void selfCheck(Path spec, List<String> failures) {
    if (compare(spec, spec).isDifferent()) {
      failures.add(spec.getFileName() + " compared with itself reports a difference");
    }
  }

  private static ChangedOpenApi compare(Path oldSpec, Path newSpec) {
    return OpenApiCompare.fromLocations(oldSpec.toString(), newSpec.toString());
  }

  /** Guards against typos in case files: both specs must be valid for the parser. */
  private static List<String> parseMessages(Path spec) throws IOException {
    ParseOptions options = new ParseOptions();
    options.setResolve(true);
    String content = new String(Files.readAllBytes(spec), StandardCharsets.UTF_8);
    SwaggerParseResult result = new OpenAPIParser().readContents(content, null, options);
    List<String> messages = new ArrayList<>();
    if (result.getOpenAPI() == null) {
      messages.add(spec.getFileName() + " cannot be parsed");
    }
    if (result.getMessages() != null) {
      result.getMessages().forEach(m -> messages.add(spec.getFileName() + " is invalid: " + m));
    }
    return messages;
  }

  private static Set<String> endpoints(List<Endpoint> endpoints) {
    return endpoints.stream()
        .map(endpoint -> endpoint.getMethod() + " " + endpoint.getPathUrl())
        .collect(Collectors.toCollection(TreeSet::new));
  }

  private static void expect(List<String> failures, String what, Object expected, Object actual) {
    if (!expected.equals(actual)) {
      failures.add(what + ": expected " + expected + " but the tool reported " + actual);
    }
  }

  /** What the tool says about a case, in the terms of {@code expected.yaml}. */
  static final class Answer {
    final boolean changed;
    final Map<String, DiffResult> operations = new TreeMap<>();
    final Set<String> added;
    final Set<String> removed;
    final DiffResult result;

    Answer(ChangedOpenApi diff) {
      changed = diff.isDifferent();
      diff.getChangedOperations().stream()
          .filter(operation -> operation.isDifferent())
          .forEach(
              operation ->
                  operations.put(
                      operation.getHttpMethod() + " " + operation.getPathUrl(),
                      operation.isChanged()));
      added = endpoints(diff.getNewEndpoints());
      removed = endpoints(diff.getMissingEndpoints());
      result = diff.isChanged();
    }
  }

  /** What happened when a case ran, kept for the report. */
  static final class Outcome {
    /** The label and the reason from the checklist; null when the case must pass. */
    final String skipReason;
    /** Every way the case fails; empty when it passes. */
    final List<String> failures = new ArrayList<>();
    /** The failures that are not a wrong answer: a parser message or an exception, for example. */
    final List<String> messages = new ArrayList<>();
    /** Null when the tool gave no answer. */
    Answer answer;

    Outcome(String skipReason) {
      this.skipReason = skipReason;
    }

    boolean passed() {
      return failures.isEmpty();
    }
  }
}
