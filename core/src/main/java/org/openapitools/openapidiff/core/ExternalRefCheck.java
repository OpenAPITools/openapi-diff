package org.openapitools.openapidiff.core;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Fails early when a spec still holds a $ref pointing outside the document.
 *
 * <p>The diff engine only follows refs inside the spec ({@code #/components/...}). swagger-parser
 * normally copies refs from other files into the components; when it cannot (file not found, or a
 * relative ref in a spec passed as text), the external ref survives and would otherwise fail deep
 * inside the comparison with an unhelpful error.
 */
final class ExternalRefCheck {
  static final String HINT_LOCATION =
      "Check that the referenced file exists relative to the spec location.";
  static final String HINT_CONTENT =
      "Relative refs cannot be resolved when the spec is passed as text; "
          + "pass the spec's file location instead.";
  static final String HINT_PARSED =
      "Parse the spec with ParseOptions.setResolve(true) so swagger-parser inlines them.";

  private final Set<String> externalRefs = new TreeSet<>();
  // Parsed specs may hold cycles (e.g. fully resolved recursive schemas): visit each object once.
  private final Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());

  private ExternalRefCheck() {}

  /**
   * @param spec the parsed spec
   * @param name "old" or "new", used in the error message
   * @param hint likely cause, used in the error message
   * @param parserMessages swagger-parser's messages, which often explain the failure
   * @throws IllegalArgumentException if the spec holds a ref outside the document
   */
  static void check(OpenAPI spec, String name, String hint, List<String> parserMessages) {
    ExternalRefCheck check = new ExternalRefCheck();
    check.components(spec.getComponents());
    if (spec.getPaths() != null) {
      spec.getPaths().values().forEach(check::pathItem);
    }
    if (check.externalRefs.isEmpty()) {
      return;
    }
    StringBuilder message =
        new StringBuilder(
            String.format(
                "The %s OpenAPI spec has $refs to other documents that could not be resolved: %s. "
                    + "openapi-diff only compares refs inside the spec. %s",
                name, String.join(", ", check.externalRefs), hint));
    if (parserMessages != null && !parserMessages.isEmpty()) {
      message.append(" Parser messages: ").append(String.join("; ", parserMessages));
    }
    throw new IllegalArgumentException(message.toString());
  }

  private void components(Components components) {
    if (components == null) {
      return;
    }
    each(components.getSchemas(), this::schema);
    each(components.getParameters(), this::parameter);
    each(components.getRequestBodies(), this::requestBody);
    each(components.getResponses(), this::response);
    each(components.getHeaders(), this::header);
  }

  private void pathItem(PathItem pathItem) {
    if (!firstVisit(pathItem)) {
      return;
    }
    ref(pathItem.get$ref());
    each(pathItem.getParameters(), this::parameter);
    for (Operation operation : pathItem.readOperations()) {
      each(operation.getParameters(), this::parameter);
      requestBody(operation.getRequestBody());
      each(operation.getResponses(), this::response);
    }
  }

  private void parameter(Parameter parameter) {
    if (firstVisit(parameter)) {
      ref(parameter.get$ref());
      schema(parameter.getSchema());
      content(parameter.getContent());
    }
  }

  private void requestBody(RequestBody requestBody) {
    if (firstVisit(requestBody)) {
      ref(requestBody.get$ref());
      content(requestBody.getContent());
    }
  }

  private void response(ApiResponse response) {
    if (firstVisit(response)) {
      ref(response.get$ref());
      each(response.getHeaders(), this::header);
      content(response.getContent());
    }
  }

  private void header(Header header) {
    if (firstVisit(header)) {
      ref(header.get$ref());
      schema(header.getSchema());
      content(header.getContent());
    }
  }

  private void content(Content content) {
    each(content, this::mediaType);
  }

  private void mediaType(MediaType mediaType) {
    if (mediaType != null) {
      schema(mediaType.getSchema());
    }
  }

  @SuppressWarnings("rawtypes")
  private void schema(Schema schema) {
    if (!firstVisit(schema)) {
      return;
    }
    ref(schema.get$ref());
    each(schema.getProperties(), this::schema);
    schema(schema.getItems());
    schema(schema.getNot());
    each(schema.getAllOf(), this::schema);
    each(schema.getAnyOf(), this::schema);
    each(schema.getOneOf(), this::schema);
    if (schema.getAdditionalProperties() instanceof Schema) {
      schema((Schema) schema.getAdditionalProperties());
    }
    if (schema.getDiscriminator() != null && schema.getDiscriminator().getMapping() != null) {
      // Mapping values are refs or bare schema names; a schema name holds no '/' or '#'.
      for (String value : schema.getDiscriminator().getMapping().values()) {
        if (value != null && (value.contains("/") || value.contains("#"))) {
          ref(value);
        }
      }
    }
  }

  private void ref(String ref) {
    if (ref != null && !ref.startsWith("#")) {
      externalRefs.add(ref);
    }
  }

  private boolean firstVisit(Object object) {
    return object != null && visited.add(object);
  }

  private static <T> void each(Map<String, ? extends T> map, Consumer<T> visitor) {
    if (map != null) {
      each(map.values(), visitor);
    }
  }

  private static <T> void each(Collection<? extends T> items, Consumer<T> visitor) {
    if (items != null) {
      for (T item : items) {
        visitor.accept(item);
      }
    }
  }
}
