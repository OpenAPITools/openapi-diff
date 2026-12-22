package org.openapitools.openapidiff.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.model.*;

public class SecuritySchemeExtensionDiffTest {

  @Test
  public void testSecuritySchemeExtensionChangeIsKept() {
    // x-test-security-scheme is diffed by TestSecuritySchemeExtensionDiff (META-INF/services).
    ChangedOpenApi changedOpenApi =
        OpenApiCompare.fromLocations(
            "security_scheme_extension_diff_1.yaml", "security_scheme_extension_diff_2.yaml");

    assertThat(changedOpenApi.getChangedOperations()).hasSize(1);
    ChangedSecurityRequirements changedSecurityRequirements =
        changedOpenApi.getChangedOperations().get(0).getSecurityRequirements();
    assertThat(changedSecurityRequirements).isNotNull();
    assertThat(changedSecurityRequirements.getChanged()).hasSize(1);
    ChangedSecurityRequirement changedSecurityRequirement =
        changedSecurityRequirements.getChanged().get(0);
    assertThat(changedSecurityRequirement.getChanged()).hasSize(1);
    ChangedExtensions extensions = changedSecurityRequirement.getChanged().get(0).getExtensions();
    assertThat(extensions).isNotNull();
    assertThat(extensions.getChanged()).containsOnlyKeys("x-test-security-scheme");
    assertThat(changedOpenApi.isCompatible()).isTrue();
  }
}
