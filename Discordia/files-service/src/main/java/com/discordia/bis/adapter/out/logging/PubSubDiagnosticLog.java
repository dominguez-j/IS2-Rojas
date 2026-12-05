package com.discordia.bis.adapter.out.logging;

import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.google.pubsub.v1.PubsubMessage;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;

/** Transport diagnostics use bounded SDK IDs and fixed reasons, never payloads or attributes. */
@Slf4j
public final class PubSubDiagnosticLog {
  private PubSubDiagnosticLog() {}

  public static void received(PubsubMessage message) {
    event(log.atInfo(), message, "pubsub.message.received")
        .addKeyValue("payload_bytes", message.getData().size())
        .log("Pub/Sub message received");
  }

  public static void ignored(PubsubMessage message, String reason) {
    event(log.atInfo(), message, "pubsub.message.ignored")
        .addKeyValue("event.outcome", "ignored")
        .addKeyValue("event.reason", reason)
        .log("Pub/Sub event is outside the configured validation scope");
  }

  public static void malformedRecorded(PubsubMessage message, RuntimeException failure) {
    var entry =
        event(log.atWarn(), message, "pubsub.message.invalid")
            .addKeyValue("event.outcome", "invalid")
            .addKeyValue("error.code", "INVALID_GCS_EVENT_RECORDED")
            .addKeyValue("error.type", failure.getClass().getSimpleName());
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log(
        "Invalid Pub/Sub event recorded before acknowledgement; inspect the contract failure");
  }

  public static void replyRequested(PubsubMessage message, ValidationProgress progress) {
    boolean terminal = progress == ValidationProgress.TERMINAL;
    event(
            log.atInfo(),
            message,
            terminal ? "pubsub.message.ack_requested" : "pubsub.message.nack_requested")
        .addKeyValue("event.outcome", terminal ? "terminal" : "retry")
        .addKeyValue("validation_progress", progress.name())
        .log("Pub/Sub acknowledgement action requested; delivery is not a validation result");
  }

  public static void unrecorded(PubsubMessage message, RuntimeException failure) {
    var entry =
        event(log.atWarn(), message, "validation.receive")
            .addKeyValue("event.outcome", "retry")
            .addKeyValue("error.type", failure.getClass().getSimpleName())
            .addKeyValue("error.code", "VALIDATION_RESULT_UNRECORDED");
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log("Validation admission or outcome could not be recorded; requesting redelivery");
  }

  private static LoggingEventBuilder event(
      LoggingEventBuilder builder, PubsubMessage message, String action) {
    String id = message.getMessageId();
    return builder
        .addKeyValue("event.action", action)
        .addKeyValue(
            "pubsub_message_id", id.matches("[A-Za-z0-9_-]{1,200}") ? id : "INVALID_MESSAGE_ID");
  }
}
