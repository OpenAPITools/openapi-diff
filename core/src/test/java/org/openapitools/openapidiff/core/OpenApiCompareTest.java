package org.openapitools.openapidiff.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;

/** Entry points of {@link OpenApiCompare}: each spec is validated before comparing. */
public class OpenApiCompareTest {

  private static final String EXTERNAL_REF = "openApiCompare/external-ref.yaml";
  private static final String MISSING_FILE = "openApiCompare/external-ref-missing-file.yaml";
  private static final String MISSING_REF = "./missing/common.yaml#/components/schemas/Err";

  @Test
  public void externalRefsThatResolveStillCompare() {
    ChangedOpenApi result = OpenApiCompare.fromLocations(EXTERNAL_REF, EXTERNAL_REF);

    assertThat(result.getNewSpecOpenApi().getComponents().getSchemas()).containsKey("Err");
  }

  @Test
  public void unresolvedExternalRefInNewSpecFailsBeforeComparing() {
    assertThatThrownBy(() -> OpenApiCompare.fromLocations(EXTERNAL_REF, MISSING_FILE))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("new OpenAPI spec")
        .hasMessageContaining(MISSING_REF)
        .hasMessageContaining("relative to the file that references it")
        .hasMessageContaining("Unable to load RELATIVE ref");
  }

  @Test
  public void unresolvedExternalRefInOldSpecNamesOldSpec() {
    assertThatThrownBy(() -> OpenApiCompare.fromLocations(MISSING_FILE, EXTERNAL_REF))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("old OpenAPI spec")
        .hasMessageContaining(MISSING_REF);
  }

  @Test
  public void relativeRefInSpecPassedAsTextFails() throws IOException {
    String content = readResource(EXTERNAL_REF);

    assertThatThrownBy(() -> OpenApiCompare.fromContents(content, content))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("old OpenAPI spec")
        .hasMessageContaining("./common.yaml#/components/schemas/Err")
        .hasMessageContaining("passed as text");
  }

  @Test
  public void parsedSpecWithExternalRefFails() {
    OpenAPI spec =
        new OpenAPI()
            .components(
                new Components()
                    .addSchemas("S", new Schema<>().$ref("other.yaml#/components/schemas/X")));

    assertThatThrownBy(() -> OpenApiCompare.fromSpecifications(new OpenAPI(), spec))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("new OpenAPI spec")
        .hasMessageContaining("other.yaml#/components/schemas/X")
        .hasMessageContaining("setResolve(true)");
  }

  @Test
  public void unreadableSpecFails() {
    assertThatThrownBy(
            () -> OpenApiCompare.fromLocations("openApiCompare/does-not-exist.yaml", EXTERNAL_REF))
        .hasMessage("Cannot read old OpenAPI spec");
  }

  @Test
  public void missingSpecFails() {
    assertThatThrownBy(() -> OpenApiCompare.fromSpecifications(new OpenAPI(), null))
        .hasMessage("Cannot read new OpenAPI spec");
  }

  private static String readResource(String name) throws IOException {
    try (InputStream in = OpenApiCompareTest.class.getClassLoader().getResourceAsStream(name);
        Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name())) {
      return scanner.useDelimiter("\\A").next();
    }
  }
}
