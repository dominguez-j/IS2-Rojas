package com.discordia.bis.adapter.out.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.cloud.storage.StorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FailureDiagnosticsTest {
  @ParameterizedTest
  @CsvSource({
    "0, no HTTP status",
    "400, request arguments",
    "401, authentication",
    "403, denied access",
    "404, absent",
    "409, conflict",
    "412, precondition",
    "429, throttled",
    "500, temporary",
    "502, temporary",
    "503, temporary",
    "504, temporary",
    "418, HTTP status"
  })
  void explainsStatusesWithoutEchoingUntrustedMessages(int status, String explanation) {
    var failure =
        new StorageException(status, "secret https://signed.invalid?token=private\nforged");
    var fields = FailureDiagnostics.describe(failure);
    assertThat(fields).containsEntry("provider_status_code", status);
    assertThat(fields.get("error.description").toString()).contains(explanation);
    assertThat(fields.toString()).doesNotContain("secret", "signed.invalid", "private", "forged");
  }

  @Test
  void reportsOnlyAllowlistedReasonsAndFixedMessageClassifications() {
    var recognized =
        new StorageException(400, "Invalid bucket name: private-value", "invalid", null);
    assertThat(FailureDiagnostics.describe(recognized))
        .containsEntry("provider_reason", "invalid")
        .containsEntry(
            "error.description",
            "GCS rejected an invalid bucket name; use a bare name without URI, path or whitespace");
    var unknown =
        new StorageException(
            400, "secret", "secret-provider-reason", new IllegalStateException("secret-cause"));
    assertThat(FailureDiagnostics.describe(unknown))
        .containsEntry("provider_reason", "UNAVAILABLE_OR_UNRECOGNIZED")
        .containsEntry("error.cause.type", "IllegalStateException");
    assertThat(FailureDiagnostics.describe(unknown).toString()).doesNotContain("secret");
  }

  @ParameterizedTest
  @CsvSource({
    "legacy ACL with uniform bucket-level access, legacy ACL",
    "generation is required for secret-object, explicit object generation"
  })
  void recognizesProviderRequirementsWithoutCopyingResourceNames(
      String message, String description) {
    var fields = FailureDiagnostics.describe(new StorageException(400, message));
    assertThat(fields.get("error.description").toString()).contains(description);
    assertThat(fields.toString()).doesNotContain("secret-object");
  }

  @ParameterizedTest
  @CsvSource({
    "gs://private-bucket, URI_INSTEAD_OF_NAME",
    "bucket/path, PATH_INSTEAD_OF_NAME",
    "bucket name, CONTAINS_WHITESPACE",
    "UPPERCASE, INVALID_NAME_SHAPE",
    "valid-bucket, BARE_NAME"
  })
  void diagnosesBucketShapeWithoutLoggingTheValue(String bucket, String shape) {
    assertThat(FailureDiagnostics.bucketFormat(bucket)).isEqualTo(shape);
    assertThat(FailureDiagnostics.bucketFormat(null)).isEqualTo("EMPTY");
    assertThat(FailureDiagnostics.bucketFormat("")).isEqualTo("EMPTY");
  }
}
