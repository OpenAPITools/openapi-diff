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
    summary.append("| Area | Object | Cases | Pass | Known failures | New failures |\n");
    summary.append("|---|---|---:|---:|---:|---:|\n");
    int[] totals = new int[4];
    for (Area area : areas) {
      int pass = 0;
      int known = 0;
      int failing = 0;
      StringBuilder areaFailures = new StringBuilder();
      for (Case testCase : area.cases.values()) {
        Outcome outcome = outcomes.get(testCase.id());
        if (outcome == null || (outcome.passed() && outcome.knownFailure == null)) {
          pass++;
          continue;
        }
        if (outcome.knownFailure != null && !outcome.passed()) {
          known++;
        } else {
          failing++;
        }
        areaFailures.append("- `").append(testCase.name).append("`");
        if (outcome.passed()) {
          areaFailures.append(" passes now: remove it from known-failures");
        } else if (outcome.knownFailure != null) {
          areaFailures.append(": ").append(outcome.knownFailure);
        } else {
          areaFailures.append(" (not listed as known)");
        }
        areaFailures.append("\n");
        outcome.failures.forEach(
            failure -> areaFailures.append("  - ").append(failure).append("\n"));
      }
      int[] row = {area.cases.size(), pass, known, failing};
      summary.append("| ").append(area.name).append(" | ").append(area.object);
      for (int i = 0; i < row.length; i++) {
        summary.append(" | ").append(row[i]);
        totals[i] += row[i];
      }
      summary.append(" |\n");
      if (areaFailures.length() > 0) {
        failures.append("\n### ").append(area.name).append("\n\n").append(areaFailures);
      }
      if (!area.skips.isEmpty()) {
        failures.append("\nNot applicable in ").append(area.name).append(":\n\n");
        area.skips.forEach(
            (name, reason) ->
                failures.append("- `").append(name).append("`: ").append(reason).append("\n"));
      }
    }
    summary.append("| **total** | ");
    for (int total : totals) {
      summary.append(" | ").append(total);
    }
    summary.append(" |\n\n");
    summary.append(
        "New failures are not listed in known-failures, or are listed but pass now.\n\n");
    summary.append("## Known failures\n");
    summary.append(failures);

    Path report = Paths.get("target", "diff-report.md");
    Files.createDirectories(report.getParent());
    Files.write(report, summary.toString().getBytes(StandardCharsets.UTF_8));
  }
}
