package org.openapitools.openapidiff.core.diff;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.openapitools.openapidiff.core.diff.DiffSuite.Area;
import org.openapitools.openapidiff.core.diff.DiffSuite.Case;
import org.openapitools.openapidiff.core.diff.DiffTest.Answer;
import org.openapitools.openapidiff.core.diff.DiffTest.Outcome;

/**
 * Writes {@code target/diff-report/}: {@code diff-results.json} with everything there is to know
 * about the suite, and the page that shows it.
 */
final class DiffReport {

  private static final String PAGE = "index.html";
  private static final ObjectMapper JSON = new ObjectMapper();

  private DiffReport() {}

  static void write(List<Area> areas, Map<String, Outcome> outcomes) throws IOException {
    ObjectNode results = JSON.createObjectNode();
    addObjects(results.putObject("objects"));
    ObjectNode areaNodes = results.putObject("areas");
    ArrayNode caseNodes = results.putArray("cases");
    for (Area area : areas) {
      ObjectNode areaNode = areaNodes.putObject(area.name).put("title", area.object);
      areaNode.set("not-applicable", JSON.valueToTree(area.notApplicable));
      Set<String> names = new LinkedHashSet<>(area.listed.keySet());
      names.addAll(area.cases.keySet());
      for (String name : names) {
        Case testCase = area.cases.get(name);
        if (testCase != null && outcomes.containsKey(testCase.id())) {
          addCase(caseNodes.addObject(), testCase, outcomes.get(testCase.id()));
        }
      }
    }

    Path target = Files.createDirectories(Paths.get("target", "diff-report"));
    JSON.writerWithDefaultPrettyPrinter()
        .writeValue(target.resolve("diff-results.json").toFile(), results);
    try (InputStream page = DiffReport.class.getResourceAsStream("/diff-report/" + PAGE)) {
      Files.copy(page, target.resolve(PAGE), StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** The objects of the specification, their fields, and the object that each field holds. */
  private static void addObjects(ObjectNode objects) {
    for (String object : DiffSuite.SCHEMA.objects()) {
      ObjectNode fields = objects.putObject(object);
      DiffSuite.SCHEMA
          .fields(object)
          .forEach(
              (field, shape) ->
                  fields
                      .putObject(field)
                      .put("type", shape)
                      .put("holds", DiffSuite.SCHEMA.nested(object, field)));
    }
  }

  private static void addCase(ObjectNode node, Case testCase, Outcome outcome) throws IOException {
    boolean skipped = outcome.skipReason != null;
    node.put("case", testCase.id());
    node.put("status", outcome.passed() == skipped ? "fail" : skipped ? "skipped" : "pass");
    node.put("description", testCase.area.listed.getOrDefault(testCase.name, ""));
    if (skipped) {
      String[] parts = outcome.skipReason.split(": ", 2);
      node.put("label", parts[0]).put("reason", parts[parts.length - 1]);
    }
    node.put("old", read(testCase.oldSpec()));
    node.put("new", read(testCase.newSpec()));
    node.set("expected", testCase.expected);
    if (outcome.answer != null) {
      addAnswer(node.putObject("tool"), outcome.answer);
    }
    node.set("messages", JSON.valueToTree(outcome.messages));
  }

  private static void addAnswer(ObjectNode node, Answer answer) {
    node.put("changed", answer.changed);
    ObjectNode operations = node.putObject("operations");
    answer.operations.forEach((name, result) -> operations.put(name, result.getValue()));
    node.set("added", JSON.valueToTree(new ArrayList<>(answer.added)));
    node.set("removed", JSON.valueToTree(new ArrayList<>(answer.removed)));
    node.put("result", answer.result.getValue());
  }

  private static String read(Path file) throws IOException {
    return Files.exists(file) ? new String(Files.readAllBytes(file), StandardCharsets.UTF_8) : "";
  }
}
