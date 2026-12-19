package org.openapitools.openapidiff.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;

/** External $refs that swagger-parser could not inline must fail early with a clear message. */
public class Issue810Test {

  private static final String VALID = "issue-810/valid.yaml";
  private static final String MISSING_FILE = "issue-810/missing-file.yaml";
  private static final String MISSING_REF = "./missing/common.yaml#/components/schemas/Err";

  @Test
  public void resolvableExternalRefsStillCompare() {
    ChangedOpenApi result = OpenApiCompare.fromLocations(VALID, VALID);

    assertThat(result.isUnchanged()).isTrue();
  }

  @Test
  public void missingReferencedFileNamesRefAndNewSpec() {
    assertThatThrownBy(() -> OpenApiCompare.fromLocations(VALID, MISSING_FILE))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("new OpenAPI spec")
        .hasMessageContaining(MISSING_REF)
        .hasMessageContaining("relative to the spec location");
  }

  @Test
  public void missingReferencedFileNamesOldSpec() {
    assertThatThrownBy(() -> OpenApiCompare.fromLocations(MISSING_FILE, VALID))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("old OpenAPI spec")
        .hasMessageContaining(MISSING_REF);
  }

  @Test
  public void relativeRefInSpecPassedAsTextIsReported() throws IOException {
    String content = readResource(VALID);

    assertThatThrownBy(() -> OpenApiCompare.fromContents(content, content))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("old OpenAPI spec")
        .hasMessageContaining("./common.yaml#/components/schemas/Err")
        .hasMessageContaining("passed as text");
  }

  @Test
  public void nestedExternalRefInParsedSpecIsReported() {
    Schema<?> list =
        new ArraySchema().items(new Schema<>().$ref("other.yaml#/components/schemas/Item"));
    OpenAPI spec =
        new OpenAPI()
            .components(
                new Components()
                    .addSchemas("Wrapper", new ObjectSchema().addProperty("list", list)));

    assertThatThrownBy(() -> OpenApiCompare.fromSpecifications(new OpenAPI(), spec))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("new OpenAPI spec")
        .hasMessageContaining("other.yaml#/components/schemas/Item");
  }

  private static String readResource(String name) throws IOException {
    try (InputStream in = Issue810Test.class.getClassLoader().getResourceAsStream(name);
        Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name())) {
      return scanner.useDelimiter("\\A").next();
    }
  }
}
