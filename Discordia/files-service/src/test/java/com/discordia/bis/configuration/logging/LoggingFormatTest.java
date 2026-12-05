package com.discordia.bis.configuration.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.adapter.exception.PublicationNotConfirmed;
import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import java.util.Arrays;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    properties = {
      "logging.structured.format.console=ecs",
      "logging.structured.json.customizer=com.discordia.bis.configuration.logging.CloudLoggingJsonCustomizer",
      "logging.structured.ecs.service.version=test-version",
      "logging.structured.ecs.service.environment=test"
    })
class LoggingFormatTest {
  @Test
  void rendersSanitizedDescriptionAndCauseAsStructuredJson(CapturedOutput output) {
    var failure =
        new PublicationNotConfirmed(
            "CONFIRMATION_TIMEOUT", new TimeoutException("private signed URL"));
    var entry =
        LoggerFactory.getLogger(LoggingFormatTest.class)
            .atWarn()
            .addKeyValue("event.action", "diagnostics.format.test");
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log("diagnostic-format-check");
    var line =
        Arrays.stream(output.getOut().split("\\R"))
            .filter(value -> value.contains("diagnostic-format-check"))
            .findFirst()
            .orElseThrow();
    var json = JsonMapper.builder().build().readTree(line);
    assertThat(json.get("error").get("description").asString()).contains("confirmation timed out");
    assertThat(json.get("broker_failure").asString()).isEqualTo("CONFIRMATION_TIMEOUT");
    assertThat(line).contains("TimeoutException").doesNotContain("private signed URL");
    assertThat(json.get("severity").asString()).isEqualTo("WARNING");
  }

  @Test
  void emitsOneLineJsonWithGoogleSeverityAndExplicitCorrelation(CapturedOutput output) {
    LoggerFactory.getLogger(LoggingFormatTest.class)
        .atWarn()
        .addKeyValue("event.action", "format.test")
        .addKeyValue("event.outcome", "retry")
        .addKeyValue("task_id", "safe-correlation-id")
        .log("structured-format-check");
    var line =
        Arrays.stream(output.getOut().split("\\R"))
            .filter(value -> value.contains("structured-format-check"))
            .findFirst()
            .orElseThrow();
    var json = JsonMapper.builder().build().readTree(line);
    assertThat(json.get("severity").asString()).isEqualTo("WARNING");
    assertThat(json.get("message").asString()).isEqualTo("structured-format-check");
    assertThat(json.get("task_id").asString()).isEqualTo("safe-correlation-id");
    assertThat(json.has("@timestamp")).isTrue();
    assertThat(line).contains("test-version", "test", "format.test");
    assertThat(json.has("trace.id")).isFalse();
    assertThat(json.has("span.id")).isFalse();
  }
}
