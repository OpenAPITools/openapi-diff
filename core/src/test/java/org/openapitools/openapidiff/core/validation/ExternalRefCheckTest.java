package org.openapitools.openapidiff.core.validation;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class ExternalRefCheckTest {

  private static final String EXTERNAL = "other.yaml#/components/schemas/Item";
  private static final String HINT = "Some hint.";

  static Stream<Arguments> externalRefLocations() {
    return Stream.of(
        Arguments.of("component schema", withSchema(ref())),
        Arguments.of("schema property", withSchema(new ObjectSchema().addProperty("p", ref()))),
        Arguments.of("array items", withSchema(new ArraySchema().items(ref()))),
        Arguments.of("allOf", withSchema(new ComposedSchema().addAllOfItem(ref()))),
        Arguments.of("anyOf", withSchema(new ComposedSchema().addAnyOfItem(ref()))),
        Arguments.of("oneOf", withSchema(new ComposedSchema().addOneOfItem(ref()))),
        Arguments.of("not", withSchema(new Schema<>().not(ref()))),
        Arguments.of(
            "additionalProperties", withSchema(new ObjectSchema().additionalProperties(ref()))),
        Arguments.of(
            "discriminator mapping",
            withSchema(
                new ComposedSchema()
                    .discriminator(new Discriminator().propertyName("k").mapping("a", EXTERNAL)))),
        Arguments.of("path item", withPathItem(new PathItem().$ref(EXTERNAL))),
        Arguments.of(
            "path item parameter", withPathItem(new PathItem().addParametersItem(param()))),
        Arguments.of(
            "operation parameter", withOperation(new Operation().addParametersItem(param()))),
        Arguments.of(
            "parameter schema",
            withOperation(new Operation().addParametersItem(new Parameter().schema(ref())))),
        Arguments.of(
            "parameter content",
            withOperation(new Operation().addParametersItem(new Parameter().content(content())))),
        Arguments.of(
            "request body",
            withOperation(new Operation().requestBody(new RequestBody().$ref(EXTERNAL)))),
        Arguments.of(
            "request body content",
            withOperation(new Operation().requestBody(new RequestBody().content(content())))),
        Arguments.of("response", withResponse(new ApiResponse().$ref(EXTERNAL))),
        Arguments.of("response content", withResponse(new ApiResponse().content(content()))),
        Arguments.of(
            "response header", withResponse(new ApiResponse().addHeaderObject("h", header()))),
        Arguments.of(
            "header schema",
            withResponse(new ApiResponse().addHeaderObject("h", new Header().schema(ref())))),
        Arguments.of(
            "component parameter",
            new OpenAPI().components(new Components().addParameters("p", param()))),
        Arguments.of(
            "component request body",
            new OpenAPI()
                .components(
                    new Components().addRequestBodies("b", new RequestBody().$ref(EXTERNAL)))),
        Arguments.of(
            "component response",
            new OpenAPI()
                .components(new Components().addResponses("r", new ApiResponse().$ref(EXTERNAL)))),
        Arguments.of(
            "component header",
            new OpenAPI().components(new Components().addHeaders("h", header()))));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("externalRefLocations")
  public void reportsExternalRefIn(String location, OpenAPI spec) {
    assertThatThrownBy(() -> check(spec))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(EXTERNAL);
  }

  @Test
  public void acceptsRefsInsideTheSpec() {
    OpenAPI spec =
        withSchema(
                new ObjectSchema().addProperty("p", new Schema<>().$ref("#/components/schemas/X")))
            .paths(
                new Paths()
                    .addPathItem(
                        "/p",
                        new PathItem()
                            .get(
                                new Operation()
                                    .addParametersItem(
                                        new Parameter().$ref("#/components/parameters/P"))
                                    .responses(
                                        new ApiResponses()
                                            .addApiResponse(
                                                "200",
                                                new ApiResponse()
                                                    .$ref("#/components/responses/R"))))));

    assertThatCode(() -> check(spec)).doesNotThrowAnyException();
  }

  @Test
  public void acceptsSchemaNameInDiscriminatorMapping() {
    OpenAPI spec =
        withSchema(
            new ComposedSchema()
                .discriminator(new Discriminator().propertyName("k").mapping("dog", "Dog")));
    spec.getComponents().addSchemas("Dog", new ObjectSchema());

    assertThatCode(() -> check(spec)).doesNotThrowAnyException();
  }

  @Test
  public void reportsFileNameInDiscriminatorMapping() {
    OpenAPI spec =
        withSchema(
            new ComposedSchema()
                .discriminator(new Discriminator().propertyName("k").mapping("dog", "dog.yaml")));

    assertThatThrownBy(() -> check(spec)).hasMessageContaining("dog.yaml");
  }

  @Test
  public void terminatesOnSchemaCycles() {
    Schema<Object> node = new ObjectSchema();
    node.addProperty("next", node);

    assertThatCode(() -> check(withSchema(node))).doesNotThrowAnyException();
  }

  @Test
  public void messageNamesSpecRefsHintAndParserMessages() {
    OpenAPI spec =
        withSchema(
            new ObjectSchema()
                .addProperty("b", new Schema<>().$ref("b.yaml#/X"))
                .addProperty("a", new Schema<>().$ref("a.yaml#/X"))
                .addProperty("a2", new Schema<>().$ref("a.yaml#/X")));
    List<String> parserMessages = Arrays.asList("Unable to load a.yaml", "Unable to load b.yaml");

    assertThatThrownBy(() -> ExternalRefCheck.check(spec, "old", HINT, parserMessages))
        .hasMessage(
            "The old OpenAPI spec has $refs to other documents that could not be resolved: "
                + "a.yaml#/X, b.yaml#/X. openapi-diff only compares refs inside the spec. "
                + "Some hint. Parser messages: Unable to load a.yaml; Unable to load b.yaml");
  }

  @Test
  public void messageOmitsParserMessagesWhenThereAreNone() {
    assertThatThrownBy(() -> check(withSchema(ref())))
        .hasMessageEndingWith(HINT)
        .hasMessageNotContaining("Parser messages");
  }

  private static void check(OpenAPI spec) {
    ExternalRefCheck.check(spec, "new", HINT, Collections.emptyList());
  }

  private static Schema<?> ref() {
    return new Schema<>().$ref(EXTERNAL);
  }

  private static Parameter param() {
    return new Parameter().$ref(EXTERNAL);
  }

  private static Header header() {
    return new Header().$ref(EXTERNAL);
  }

  private static Content content() {
    return new Content().addMediaType("application/json", new MediaType().schema(ref()));
  }

  private static OpenAPI withSchema(Schema<?> schema) {
    return new OpenAPI().components(new Components().addSchemas("S", schema));
  }

  private static OpenAPI withPathItem(PathItem pathItem) {
    return new OpenAPI().paths(new Paths().addPathItem("/p", pathItem));
  }

  private static OpenAPI withOperation(Operation operation) {
    return withPathItem(new PathItem().get(operation));
  }

  private static OpenAPI withResponse(ApiResponse response) {
    return withOperation(
        new Operation().responses(new ApiResponses().addApiResponse("200", response)));
  }
}
