package org.openapitools.openapidiff.core.diff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import org.openapitools.openapidiff.core.diff.DiffSuite.Area;
import org.openapitools.openapidiff.core.diff.DiffSuite.Case;
import org.openapitools.openapidiff.core.diff.DiffTest.Outcome;

/**
 * Writes {@code target/diff-report.md}: per area, what is covered and where the tool falls short.
 */
final class DiffReport {

  private DiffReport() {}

  static void write(List<Area> areas, Map<String, Outcome> outcomes) throws IOException {
    StringBuilder summary = new StringBuilder();
    StringBuilder failures = new StringBuilder();
    summary.append("# Case suite report\n\n");
    summary.append(
        "| Area | Object | Cases | Pass | Not covered yet | Bug | Won't cover | Failing |\n");
    summary.append("|---|---|---:|---:|---:|---:|---:|---:|\n");
    int[] totals = new int[6];
    for (Area area : areas) {
      int pass = 0;
      int[] skipped = new int[DiffSuite.SKIP_LABELS.size()];
      int failing = 0;
      StringBuilder areaFailures = new StringBuilder();
      for (Case testCase : area.cases.values()) {
        Outcome outcome = outcomes.get(testCase.id());
        if (outcome == null || (outcome.passed() && outcome.skipReason == null)) {
          pass++;
          continue;
        }
        if (outcome.skipReason != null && !outcome.passed()) {
          for (int i = 0; i < skipped.length; i++) {
            skipped[i] += outcome.skipReason.startsWith(DiffSuite.SKIP_LABELS.get(i)) ? 1 : 0;
          }
        } else {
          failing++;
        }
        areaFailures.append("- `").append(testCase.name).append("`");
        if (outcome.passed()) {
          areaFailures.append(" passes now: remove it from skipped");
        } else if (outcome.skipReason != null) {
          areaFailures.append(": ").append(outcome.skipReason);
        } else {
          areaFailures.append(" fails, and is not listed under skipped");
        }
        areaFailures.append("\n");
        outcome.failures.forEach(
            failure -> areaFailures.append("  - ").append(failure).append("\n"));
      }
      int[] row = {area.cases.size(), pass, skipped[0], skipped[1], skipped[2], failing};
      summary.append("| ").append(area.name).append(" | ").append(area.object);
      for (int i = 0; i < row.length; i++) {
        summary.append(" | ").append(row[i]);
        totals[i] += row[i];
      }
      summary.append(" |\n");
      if (areaFailures.length() > 0) {
        failures.append("\n### ").append(area.name).append("\n\n").append(areaFailures);
      }
      if (!area.notApplicable.isEmpty()) {
        failures.append("\nNot applicable in ").append(area.name).append(":\n\n");
        area.notApplicable.forEach(
            (name, reason) ->
                failures.append("- `").append(name).append("`: ").append(reason).append("\n"));
      }
    }
    summary.append("| **total** | ");
    for (int total : totals) {
      summary.append(" | ").append(total);
    }
    summary.append(" |\n\n");
    summary.append("Failing: wrong but not listed under skipped, or listed but passes now.\n\n");
    summary.append("## Skipped\n");
    summary.append(failures);

    Path report = Paths.get("target", "diff-report.md");
    Files.createDirectories(report.getParent());
    Files.write(report, summary.toString().getBytes(StandardCharsets.UTF_8));
  }
}
