package org.openapitools.openapidiff.core.model.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.compare.OpenApiDiffOptions;
import org.openapitools.openapidiff.core.model.DiffContext;
import org.openapitools.openapidiff.core.model.DiffResult;

class ChangedNumericRangeTest {

  private static final DiffContext REQUEST =
      new DiffContext(OpenApiDiffOptions.builder().build()).copyAsRequest();
  private static final DiffContext RESPONSE =
      new DiffContext(OpenApiDiffOptions.builder().build()).copyAsResponse();

  private static DiffResult maximumChanged(String oldMaximum, String newMaximum, DiffContext ctx) {
    return new ChangedNumericRange(
            null,
            null,
            new BigDecimal(oldMaximum),
            new BigDecimal(newMaximum),
            null,
            null,
            null,
            null,
            ctx)
        .isChanged();
  }

  @Test
  void sameBoundWrittenWithAnotherScaleIsNoChange() {
    assertThat(maximumChanged("10", "10.0", RESPONSE)).isEqualTo(DiffResult.NO_CHANGES);
    assertThat(maximumChanged("10", "10.0", REQUEST)).isEqualTo(DiffResult.NO_CHANGES);
    assertThat(maximumChanged("100", "1E+2", RESPONSE)).isEqualTo(DiffResult.NO_CHANGES);
  }

  @Test
  void boundsOfDifferentScaleAreComparedByValue() {
    // 1.5 -> 2 raises the maximum, although the unscaled digits go from 15 to 2
    assertThat(maximumChanged("1.5", "2", RESPONSE)).isEqualTo(DiffResult.INCOMPATIBLE);
    assertThat(maximumChanged("1.5", "2", REQUEST)).isEqualTo(DiffResult.COMPATIBLE);
    // 2 -> 1.5 lowers it
    assertThat(maximumChanged("2", "1.5", RESPONSE)).isEqualTo(DiffResult.COMPATIBLE);
    assertThat(maximumChanged("2", "1.5", REQUEST)).isEqualTo(DiffResult.INCOMPATIBLE);
  }
}
