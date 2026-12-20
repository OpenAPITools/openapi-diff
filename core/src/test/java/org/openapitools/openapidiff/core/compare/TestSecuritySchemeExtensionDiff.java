package org.openapitools.openapidiff.core.compare;

import java.util.Objects;
import org.openapitools.openapidiff.core.model.Change;
import org.openapitools.openapidiff.core.model.Changed;
import org.openapitools.openapidiff.core.model.DiffContext;
import org.openapitools.openapidiff.core.model.DiffResult;

/**
 * Test-only {@link ExtensionDiff} for {@code x-test-security-scheme}, registered through {@code
 * META-INF/services}. It reports any change of the value as compatible.
 */
public class TestSecuritySchemeExtensionDiff implements ExtensionDiff {

  @Override
  public ExtensionDiff setOpenApiDiff(OpenApiDiff openApiDiff) {
    return this;
  }

  @Override
  public String getName() {
    return "test-security-scheme";
  }

  @Override
  public Changed diff(Change<?> extension, DiffContext context) {
    boolean different = !Objects.equals(extension.getOldValue(), extension.getNewValue());
    return () -> different ? DiffResult.COMPATIBLE : DiffResult.NO_CHANGES;
  }
}
