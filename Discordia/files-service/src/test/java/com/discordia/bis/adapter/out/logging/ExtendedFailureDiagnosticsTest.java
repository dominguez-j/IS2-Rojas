package com.discordia.bis.adapter.out.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.PublicationNotConfirmed;
import com.discordia.bis.adapter.exception.ThumbnailProviderFailure;
import com.google.api.gax.rpc.ApiException;
import com.google.api.gax.rpc.StatusCode;
import io.grpc.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExtendedFailureDiagnosticsTest {
  @ParameterizedTest
  @CsvSource({
    "BROKER_NACK, negatively acknowledged",
    "UNROUTABLE, routing key",
    "CONFIRMATION_TIMEOUT, duplicate",
    "INTERRUPTED, interrupted",
    "CONFIRMATION_FAILED, cause types"
  })
  void distinguishesBrokerFailuresWithoutPrintingItsReply(String code, String description) {
    var fields =
        FailureDiagnostics.describe(
            new PublicationNotConfirmed(code, new IllegalStateException("private broker reply")));
    assertThat(fields).containsEntry("broker_failure", code);
    assertThat(fields.get("error.description").toString()).contains(description);
    assertThat(fields.toString()).doesNotContain("private broker reply");
  }

  @Test
  void reportsThumbnailHttpStatusWithoutSignedUrlOrResponseBody() {
    var fields =
        FailureDiagnostics.describe(
            new ThumbnailProviderFailure(
                "HTTP_STATUS", 503, new IllegalStateException("signed URL and private body")));
    assertThat(fields)
        .containsEntry("provider_status_code", 503)
        .containsEntry("thumbnail_provider_failure", "HTTP_STATUS");
    assertThat(fields.get("error.description").toString()).contains("ImageKit");
    assertThat(fields.toString()).doesNotContain("signed URL", "private body");
    assertThat(new ThumbnailProviderFailure("private-code", -1, null).getDiagnosticCode())
        .isEqualTo("UNAVAILABLE");
    assertThat(new PublicationNotConfirmed("private-code", null).getDiagnosticCode())
        .isEqualTo("UNCONFIRMED");
  }

  @Test
  void extractsRpcCodesInsteadOfDescriptionsOrMetadata() {
    var rpc = Status.PERMISSION_DENIED.withDescription("secret endpoint").asRuntimeException();
    var fields = FailureDiagnostics.describe(rpc);
    assertThat(fields).containsEntry("provider_rpc_code", "PERMISSION_DENIED");
    assertThat(fields.toString()).doesNotContain("secret endpoint");
    var code = mock(StatusCode.class);
    when(code.getCode()).thenReturn(StatusCode.Code.UNAVAILABLE);
    var api = new ApiException(new IllegalStateException("private SDK details"), code, true);
    assertThat(FailureDiagnostics.describe(api))
        .containsEntry("provider_rpc_code", "UNAVAILABLE")
        .containsEntry("provider_retryable", true);
    assertThat(FailureDiagnostics.describe(api).toString()).doesNotContain("private SDK details");
  }
}
