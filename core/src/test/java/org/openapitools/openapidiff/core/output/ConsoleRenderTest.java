package org.openapitools.openapidiff.core.output;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import org.junit.jupiter.api.Test;
import org.openapitools.openapidiff.core.OpenApiCompare;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;

public class ConsoleRenderTest {
  @Test
  public void renderDoesNotFailWhenPropertyHasBeenRemoved() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/missing_property_1.yaml", "render/missing_property_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).isNotBlank();
  }

  @Test
  public void renderDoesNotFailWhenHTTPStatusCodeIsRange() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/range_statuscode_1.yaml", "render/range_statuscode_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).isNotBlank();
  }

  @Test
  public void renderShowsWhatsDeletedSectionWhenEndpointIsDeleted() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/delete_endpoint_1.yaml", "render/delete_endpoint_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).contains("What's Deleted");
  }

  @Test
  public void renderShowsWhatsNewSectionWhenEndpointIsAdded() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations("render/add_endpoint_1.yaml", "render/add_endpoint_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).contains("What's New");
  }

  @Test
  public void renderShowsWhatsDeprecatedSectionWhenEndpointIsDeprecated() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/deprecate_endpoint_1.yaml", "render/deprecate_endpoint_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).contains("What's Deprecated");
  }

  @Test
  public void renderShowsWhatsChangedSectionWithCorrectFormattingWhenEndpointIsChanged() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/change_endpoint_1.yaml", "render/change_endpoint_2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString())
        .contains("What's Changed")
        .containsSubsequence("- GET    /widgets", "Parameter:", "- Changed query-param-1 in query");
  }

  @Test
  public void issue870_renderDoesNotFailWhenSchemaIsNullButExampleChanged() {
    ConsoleRender render = new ConsoleRender();
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
    ChangedOpenApi diff =
        OpenApiCompare.fromLocations(
            "render/issue-865-null-schema-1.yaml", "render/issue-865-null-schema-2.yaml");
    render.render(diff, outputStreamWriter);
    assertThat(outputStream.toString()).isNotBlank();
  }
}
