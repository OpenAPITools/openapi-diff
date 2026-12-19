package org.openapitools.openapidiff.core;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.File;
import java.util.Collections;
import java.util.List;
import org.openapitools.openapidiff.core.compare.OpenApiDiff;
import org.openapitools.openapidiff.core.compare.OpenApiDiffOptions;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;
import org.openapitools.openapidiff.core.validation.ExternalRefCheck;

public class OpenApiCompare {
  private static final OpenAPIParser PARSER = new OpenAPIParser();
  private static final ParseOptions OPTIONS = new ParseOptions();

  private static final String HINT_LOCATION =
      "Check that the referenced file exists relative to the file that references it. "
          + "If it does, swagger-parser failed to inline the ref.";
  private static final String HINT_CONTENT =
      "Relative refs cannot be resolved when the spec is passed as text; "
          + "pass the spec's file location instead.";
  private static final String HINT_PARSED =
      "Parse the spec with ParseOptions.setResolve(true) so swagger-parser inlines the refs, "
          + "and check that the referenced files exist.";

  static {
    OPTIONS.setResolve(true);
  }

  private OpenApiCompare() {}

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldContent old API document location: JSON or HTTP
   * @param newContent new API document location: JSON or HTTP
   * @return Comparison result
   */
  public static ChangedOpenApi fromContents(String oldContent, String newContent) {
    return fromContents(oldContent, newContent, null);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldContent old API document location: JSON or HTTP
   * @param newContent new API document location: JSON or HTTP
   * @param auths authorization values
   * @return Comparison result
   */
  public static ChangedOpenApi fromContents(
      String oldContent, String newContent, List<AuthorizationValue> auths) {
    return fromContents(oldContent, newContent, auths, OpenApiDiffOptions.builder().build());
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldContent old API document location: JSON or HTTP
   * @param newContent new API document location: JSON or HTTP
   * @param auths authorization values
   * @param options comparison options
   * @return Comparison result
   */
  public static ChangedOpenApi fromContents(
      String oldContent,
      String newContent,
      List<AuthorizationValue> auths,
      OpenApiDiffOptions options) {
    OpenAPI oldSpec =
        validate(PARSER.readContents(oldContent, auths, OPTIONS), "old", HINT_CONTENT);
    OpenAPI newSpec =
        validate(PARSER.readContents(newContent, auths, OPTIONS), "new", HINT_CONTENT);
    return OpenApiDiff.compare(oldSpec, newSpec, options);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldFile old API document file
   * @param newFile new API document file
   * @return Comparison result
   */
  public static ChangedOpenApi fromFiles(File oldFile, File newFile) {
    return fromFiles(oldFile, newFile, null);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldFile old API document file
   * @param newFile new API document file
   * @param auths authorization values
   * @return Comparison result
   */
  public static ChangedOpenApi fromFiles(
      File oldFile, File newFile, List<AuthorizationValue> auths) {
    return fromFiles(oldFile, newFile, auths, OpenApiDiffOptions.builder().build());
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldFile old API document file
   * @param newFile new API document file
   * @param auths authorization values
   * @param options comparison options
   * @return Comparison result
   */
  public static ChangedOpenApi fromFiles(
      File oldFile, File newFile, List<AuthorizationValue> auths, OpenApiDiffOptions options) {
    return fromLocations(oldFile.getAbsolutePath(), newFile.getAbsolutePath(), auths, options);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldLocation old API document location (local or HTTP)
   * @param newLocation new API document location (local or HTTP)
   * @return Comparison result
   */
  public static ChangedOpenApi fromLocations(String oldLocation, String newLocation) {
    return fromLocations(oldLocation, newLocation, null);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldLocation old API document location (local or HTTP)
   * @param newLocation new API document location (local or HTTP)
   * @param auths authorization values
   * @return Comparison result
   */
  public static ChangedOpenApi fromLocations(
      String oldLocation, String newLocation, List<AuthorizationValue> auths) {
    return fromLocations(oldLocation, newLocation, auths, OpenApiDiffOptions.builder().build());
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldLocation old API document location (local or HTTP)
   * @param newLocation new API document location (local or HTTP)
   * @param auths authorization values
   * @param options comparison options
   * @return Comparison result
   */
  public static ChangedOpenApi fromLocations(
      String oldLocation,
      String newLocation,
      List<AuthorizationValue> auths,
      OpenApiDiffOptions options) {
    OpenAPI oldSpec =
        validate(PARSER.readLocation(oldLocation, auths, OPTIONS), "old", HINT_LOCATION);
    OpenAPI newSpec =
        validate(PARSER.readLocation(newLocation, auths, OPTIONS), "new", HINT_LOCATION);
    return OpenApiDiff.compare(oldSpec, newSpec, options);
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldSpec old API document specification
   * @param newSpec new API document specification
   * @return Comparison result
   */
  public static ChangedOpenApi fromSpecifications(OpenAPI oldSpec, OpenAPI newSpec) {
    return fromSpecifications(oldSpec, newSpec, OpenApiDiffOptions.builder().build());
  }

  /**
   * Compare two OpenAPI documents.
   *
   * @param oldSpec old API document specification
   * @param newSpec new API document specification
   * @param options comparison options
   * @return Comparison result
   */
  public static ChangedOpenApi fromSpecifications(
      OpenAPI oldSpec, OpenAPI newSpec, OpenApiDiffOptions options) {
    validate(oldSpec, "old", HINT_PARSED, Collections.emptyList());
    validate(newSpec, "new", HINT_PARSED, Collections.emptyList());
    return OpenApiDiff.compare(oldSpec, newSpec, options);
  }

  private static OpenAPI validate(SwaggerParseResult result, String name, String hint) {
    return validate(result.getOpenAPI(), name, hint, result.getMessages());
  }

  /**
   * Fails fast on a spec the comparison cannot handle, before comparing starts. Add new checks
   * here.
   *
   * @param name "old" or "new", used in error messages
   * @param hint likely cause of unresolved refs for how the spec was read
   * @param parserMessages swagger-parser's messages, which often explain a failure
   */
  private static OpenAPI validate(
      OpenAPI spec, String name, String hint, List<String> parserMessages) {
    notNull(spec, name);
    ExternalRefCheck.check(spec, name, hint, parserMessages);
    return spec;
  }

  private static OpenAPI notNull(OpenAPI spec, String type) {
    if (spec == null) {
      throw new RuntimeException(String.format("Cannot read %s OpenAPI spec", type));
    }
    return spec;
  }
}
