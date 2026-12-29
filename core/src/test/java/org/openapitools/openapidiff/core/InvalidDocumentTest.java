package org.openapitools.openapidiff.core;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Documents that are not valid cannot be cases; these check that the tool refuses them. */
public class InvalidDocumentTest {

  @Test
  public void securityRequirementNamesAnUnknownScheme() {
    assertThrows(
        IllegalArgumentException.class,
        () -> OpenApiCompare.fromLocations("security_diff_3.yaml", "security_diff_3.yaml"));
    assertThrows(
        IllegalArgumentException.class,
        () -> OpenApiCompare.fromLocations("security_diff_4.yaml", "security_diff_4.yaml"));
  }

  @Test
  public void securityRequirementWithoutAnySchemeDefinitions() {
    assertThrows(
        IllegalArgumentException.class,
        () -> OpenApiCompare.fromLocations("security_diff_5.yaml", "security_diff_5.yaml"));
  }
}
