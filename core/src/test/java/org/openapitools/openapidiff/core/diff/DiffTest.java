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
    String knownFailure = testCase.area.knownFailures.get(testCase.name);
    List<String> detection = check(testCase);
    List<String> verdict = detection.isEmpty() ? checkVerdict(testCase) : new ArrayList<>();
    Outcome outcome = new Outcome(detection, verdict, knownFailure);
    List<String> failures = outcome.failures;
    synchronized (OUTCOMES) {
      OUTCOMES.put(testCase.id(), outcome);
    }
    System.out.println(line(testCase, outcome));
    if (knownFailure != null) {
      if (failures.isEmpty()) {
        throw new AssertionFailedError(
            testCase.id()
                + " passes now: remove it from known-failures in "
                + testCase.area.name
                + "/"
                + DiffSuite.CHECKLIST_FILE);
      }
      if (knownFailure.startsWith("verdict:") != detection.isEmpty()) {
        throw new AssertionFailedError(
            testCase.id()
                + ": the known-failures note must start with 'verdict:' only when the change is seen"
                + " in the right place, but the result is\n  - "
                + String.join("\n  - ", failures));
      }
      throw new TestAbortedException("known failure: " + knownFailure);
    }
    if (!failures.isEmpty()) {
      throw new AssertionFailedError(testCase.id() + "\n  - " + String.join("\n  - ", failures));
    }
  }

  /** One console line per case, so a Maven run shows each case and not only the class total. */
  private static String line(Case testCase, Outcome outcome) {
    if (outcome.knownFailure == null) {
      return (outcome.passed() ? "  PASS   " : "  FAIL   ") + testCase.id();
    }
    if (outcome.passed()) {
      return "  FAIL   " + testCase.id() + "  (listed as a known failure, but passes)";
    }
    return "  KNOWN  " + testCase.id() + "  (" + outcome.knownFailure + ")";
  }

  /** Returns every way the case fails; empty when it passes. */
  private static List<String> check(Case testCase) {
    List<String> failures = new ArrayList<>(testCase.problems);
    if (!failures.isEmpty()) {
      return failures;
    }
    try {
      failures.addAll(parseMessages(testCase.oldSpec()));
      failures.addAll(parseMessages(testCase.newSpec()));
      if (!failures.isEmpty()) {
        return failures;
      }
      if (Arrays.equals(
          Files.readAllBytes(testCase.oldSpec()), Files.readAllBytes(testCase.newSpec()))) {
        failures.add("old.yaml and new.yaml are identical");
        return failures;
      }
      selfCheck(testCase.oldSpec(), failures);
      selfCheck(testCase.newSpec(), failures);

      ChangedOpenApi diff = compare(testCase.oldSpec(), testCase.newSpec());
      expect(failures, "changed", testCase.changed, diff.isDifferent());
      expect(failures, "operations", testCase.operations, changedOperations(diff));
      expect(failures, "added", testCase.added, endpoints(diff.getNewEndpoints()));
      expect(failures, "removed", testCase.removed, endpoints(diff.getMissingEndpoints()));
    } catch (Exception | StackOverflowError e) {
      failures.add("the tool threw " + e);
    }
    return failures;
  }

  /**
   * The verdict overall and per operation, with the default configuration. Only checked once
   * detection is right.
   */
  private static List<String> checkVerdict(Case testCase) {
    List<String> failures = new ArrayList<>();
    if (!testCase.hasVerdict()) {
      return failures;
    }
    try {
      ChangedOpenApi diff = compare(testCase.oldSpec(), testCase.newSpec());
      expect(failures, "result", testCase.result, diff.isChanged());
      Map<String, DiffResult> actual = new TreeMap<>();
      diff.getChangedOperations().stream()
          .filter(operation -> operation.isDifferent())
          .forEach(
              operation ->
                  actual.put(
                      operation.getHttpMethod() + " " + operation.getPathUrl(),
                      operation.isChanged()));
      expect(failures, "operation verdicts", testCase.operationResults, actual);
    } catch (Exception | StackOverflowError e) {
      failures.add("the tool threw " + e);
    }
    return failures;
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

  private static Set<String> changedOperations(ChangedOpenApi diff) {
    return diff.getChangedOperations().stream()
        .filter(operation -> operation.isDifferent())
        .map(operation -> operation.getHttpMethod() + " " + operation.getPathUrl())
        .collect(Collectors.toCollection(TreeSet::new));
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

  /** What happened when a case ran, kept for the report. */
  static final class Outcome {
    /** Not seen, seen in the wrong place, or a crash. */
    final List<String> detection;
    /** Seen in the right place but classified differently. */
    final List<String> verdict;

    final List<String> failures = new ArrayList<>();
    final String knownFailure;

    Outcome(List<String> detection, List<String> verdict, String knownFailure) {
      this.detection = detection;
      this.verdict = verdict;
      this.knownFailure = knownFailure;
      failures.addAll(detection);
      failures.addAll(verdict);
    }

    boolean passed() {
      return failures.isEmpty();
    }
  }
}
