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
    StringBuilder gaps = new StringBuilder();
    summary.append("# Case suite report\n\n");
    summary.append(
        "| Area | Object | Listed | Not applicable | Cases | Pass | Not detected | Wrong verdict | Failing |\n");
    summary.append("|---|---|---:|---:|---:|---:|---:|---:|---:|\n");
    int[] totals = new int[7];
    for (Area area : areas) {
      int pass = 0;
      int known = 0;
      int knownVerdict = 0;
      int failing = 0;
      StringBuilder areaGaps = new StringBuilder();
      for (Case testCase : area.cases.values()) {
        Outcome outcome = outcomes.get(testCase.id());
        if (outcome == null || (outcome.passed() && outcome.knownFailure == null)) {
          pass++;
          continue;
        }
        if (outcome.passed()) {
          failing++;
        } else if (outcome.knownFailure != null && outcome.detection.isEmpty()) {
          knownVerdict++;
        } else if (outcome.knownFailure != null) {
          known++;
        } else {
          failing++;
        }
        areaGaps.append("- `").append(testCase.name).append("`");
        if (outcome.passed()) {
          areaGaps.append(" passes now: remove it from known-failures");
        } else if (outcome.knownFailure != null) {
          areaGaps.append(": ").append(outcome.knownFailure);
        } else {
          areaGaps.append(" (not listed as known)");
        }
        areaGaps.append("\n");
        outcome.failures.forEach(failure -> areaGaps.append("  - ").append(failure).append("\n"));
      }
      int[] row = {
        area.listed.size(), area.skips.size(), area.cases.size(), pass, known, knownVerdict, failing
      };
      summary.append("| ").append(area.name).append(" | ").append(area.object);
      for (int i = 0; i < row.length; i++) {
        summary.append(" | ").append(row[i]);
        totals[i] += row[i];
      }
      summary.append(" |\n");
      if (areaGaps.length() > 0) {
        gaps.append("\n### ").append(area.name).append("\n\n").append(areaGaps);
      }
      if (!area.skips.isEmpty()) {
        gaps.append("\nSkipped rows in ").append(area.name).append(":\n\n");
        area.skips.forEach(
            (name, reason) ->
                gaps.append("- `").append(name).append("`: ").append(reason).append("\n"));
      }
    }
    summary.append("| **total** | ");
    for (int total : totals) {
      summary.append(" | ").append(total);
    }
    summary.append(" |\n\n");
    summary.append("Not detected: not seen, seen in the wrong place, or a crash. ");
    summary.append("Wrong verdict: seen in the right place, classified differently.\n\n## Gaps\n");
    summary.append(gaps);

    Path report = Paths.get("target", "diff-report.md");
    Files.createDirectories(report.getParent());
    Files.write(report, summary.toString().getBytes(StandardCharsets.UTF_8));
  }
}
