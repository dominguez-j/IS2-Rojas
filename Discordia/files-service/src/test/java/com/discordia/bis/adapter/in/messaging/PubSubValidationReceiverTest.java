package com.discordia.bis.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.exception.MalformedGcsEvent;
import com.discordia.bis.adapter.out.logging.PubSubDiagnosticLog;
import com.discordia.bis.adapter.service.ImageValidationAdapterServiceImpl;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.port.in.ImageValidationApplicationService;
import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.cloud.pubsub.v1.AckReplyConsumer;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

class PubSubValidationReceiverTest {
  private final Logger diagnosticLogger =
      (Logger) LoggerFactory.getLogger(PubSubDiagnosticLog.class);
  private final ListAppender<ILoggingEvent> diagnostics = new ListAppender<>();

  @BeforeEach
  void captureDiagnostics() {
    diagnostics.start();
    diagnosticLogger.addAppender(diagnostics);
  }

  @AfterEach
  void detachDiagnostics() {
    diagnosticLogger.detachAppender(diagnostics);
    diagnostics.stop();
  }

  private final GcsEventDecoder decoder =
      new GcsEventDecoder(
          JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build(),
          "pending-bucket");
  private final ImageValidationApplicationService handler =
      mock(ImageValidationApplicationService.class);

  private final AckReplyConsumer reply = mock(AckReplyConsumer.class);
  private final PubSubValidationReceiver receiver =
      new PubSubValidationReceiver(decoder, new ImageValidationAdapterServiceImpl(handler));

  @Test
  void acknowledgesOnlyTerminalResultsAndUsesExactGeneration() {
    var message = message();
    var command = decoder.decode(message).orElseThrow();
    assertThat(command.upload().source().generation()).isEqualTo(9_007_199_254_740_993L);
    assertThat(command.uploadedAt().getNano()).isEqualTo(123456000);
    when(handler.admit(command)).thenReturn(new ValidationAdmissionResult(true));
    receiver.receiveMessage(message, reply);
    verify(reply).ack();
    verify(reply, never()).nack();
    assertThat(actions())
        .containsExactly("pubsub.message.received", "pubsub.message.ack_requested");
  }

  @Test
  void retriesUnrecordedAdmissionWithoutStartingImageWork() {
    when(handler.admit(any())).thenThrow(new IllegalStateException("admission unavailable"));
    receiver.receiveMessage(message(), reply);
    verify(reply).nack();
    verify(reply, never()).ack();
    verify(handler, never()).validate(any());
  }

  @Test
  void retriesDatabaseOutageWithoutTreatingItAsInvalidContent() {
    when(handler.admit(any())).thenThrow(new IllegalStateException("database unavailable"));
    receiver.receiveMessage(message(), reply);
    verify(reply).nack();
    verify(handler, never()).recordMalformed(anyString(), anyString());
  }

  @Test
  void recordsMalformedAuthorizedInputAndConflictsBeforeAck() {
    var message = message().toBuilder().setData(ByteString.copyFromUtf8("{}")).build();
    receiver.receiveMessage(message, reply);
    verify(handler).recordMalformed(eq("google-message"), anyString());
    verify(reply).ack();
    verify(handler, never()).admit(any());
    assertThat(actions()).contains("pubsub.message.invalid", "pubsub.message.ack_requested");
  }

  @Test
  void recordsConflictingDurableIdentityWithoutPublishingASecondResult() {
    when(handler.admit(any())).thenThrow(new MessageConflict());
    receiver.receiveMessage(message(), reply);
    verify(handler).recordMalformed(eq("google-message"), anyString());
    verify(reply).ack();
  }

  @Test
  void malformedAuditFailureRequiresRedelivery() {
    org.mockito.Mockito.doThrow(new IllegalStateException())
        .when(handler)
        .recordMalformed(anyString(), anyString());
    receiver.receiveMessage(
        message().toBuilder().setData(ByteString.copyFromUtf8("invalid")).build(), reply);
    verify(reply).nack();
    verify(reply, never()).ack();
    assertThat(actions()).doesNotContain("pubsub.message.invalid", "pubsub.message.ack_requested");
    assertThat(actions()).contains("validation.receive", "pubsub.message.nack_requested");
  }

  @Test
  void ignoresForeignBucketsAndEventTypesWithoutSideEffects() {
    assertThat(decoder.decode(message().toBuilder().putAttributes("bucketId", "foreign").build()))
        .isEmpty();
    var ignored = message().toBuilder().putAttributes("eventType", "OBJECT_DELETE").build();
    receiver.receiveMessage(ignored, reply);
    verify(reply).ack();
    verify(handler, never()).admit(any());
    verify(handler, never()).recordMalformed(anyString(), anyString());
    assertThat(
            diagnostics.list.stream()
                .flatMap(entry -> entry.getKeyValuePairs().stream())
                .filter(pair -> pair.key.equals("event.reason"))
                .map(pair -> pair.value))
        .contains("UNEXPECTED_BUCKET", "UNSUPPORTED_EVENT_TYPE");
  }

  @Test
  void diagnosticsNeverPrintPayloadAttributesOrExternalExceptionDetails() {
    String sensitive = "private-provider-detail";
    when(handler.admit(any())).thenThrow(new IllegalStateException(sensitive));
    var original = message();
    var body =
        original.getData().toStringUtf8().replace("}", ",\"private\":\"private-provider-detail\"}");
    receiver.receiveMessage(
        original.toBuilder()
            .putAttributes("private", sensitive)
            .setData(ByteString.copyFromUtf8(body))
            .build(),
        reply);
    assertThat(diagnostics.list)
        .isNotEmpty()
        .allSatisfy(
            entry -> {
              assertThat(entry.getFormattedMessage())
                  .doesNotContain(sensitive, "pending-bucket", "pending/");
              assertThat(entry.getThrowableProxy()).isNull();
              assertThat(entry.getKeyValuePairs())
                  .allSatisfy(
                      pair ->
                          assertThat(String.valueOf(pair.value))
                              .doesNotContain(sensitive, "pending-bucket", "pending/"));
            });
    verify(reply).nack();
  }

  @Test
  void invalidMessageIdentifiersAreMaskedBeforeDiagnosticLogging() {
    receiver.receiveMessage(
        message().toBuilder().setMessageId("unsafe\nidentifier").build(), reply);
    assertThat(diagnostics.list)
        .allSatisfy(
            entry ->
                assertThat(entry.getKeyValuePairs())
                    .allSatisfy(
                        pair ->
                            assertThat(String.valueOf(pair.value))
                                .doesNotContain("unsafe", "identifier")));
  }

  private List<Object> actions() {
    return diagnostics.list.stream()
        .flatMap(entry -> entry.getKeyValuePairs().stream())
        .filter(pair -> pair.key.equals("event.action"))
        .map(pair -> pair.value)
        .toList();
  }

  @Test
  void rejectsMismatchDuplicateJsonFieldsOverflowAndOversizedPayloads() {
    var message = message();
    assertThatThrownBy(
            () ->
                decoder.decode(message.toBuilder().putAttributes("objectGeneration", "42").build()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                decoder.decode(message.toBuilder().putAttributes("payloadFormat", "NONE").build()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> decoder.decode(message.toBuilder().setMessageId("").build()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                decoder.decode(
                    message.toBuilder().setData(ByteString.copyFrom(new byte[65537])).build()))
        .isInstanceOf(IllegalArgumentException.class);
    String original = message.getData().toStringUtf8();
    String duplicated = original.replace("{", "{\"bucket\":\"another\",");
    assertThatThrownBy(
            () ->
                decoder.decode(
                    message.toBuilder().setData(ByteString.copyFromUtf8(duplicated)).build()))
        .isInstanceOf(IllegalArgumentException.class);
    String overflow = "9223372036854775808";
    assertThatThrownBy(
            () ->
                decoder.decode(
                    message.toBuilder()
                        .putAttributes("objectGeneration", overflow)
                        .setData(
                            ByteString.copyFromUtf8(original.replace("9007199254740993", overflow)))
                        .build()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void decodesEmojiUploadsAndRejectsUnknownFolders() {
    var id = UUID.randomUUID();
    var emoji = decoder.decode(message("pending/emojis/" + id)).orElseThrow();

    assertThat(emoji.upload().id()).isEqualTo(id);
    assertThat(emoji.upload().kind()).isEqualTo(UploadKind.EMOJI);
    assertThatThrownBy(() -> decoder.decode(message("pending/otros/" + id)))
        .isInstanceOf(MalformedGcsEvent.class);
  }

  private static PubsubMessage message() {
    return message("pending/" + UUID.randomUUID());
  }

  private static PubsubMessage message(String key) {
    return PubsubMessage.newBuilder()
        .setMessageId("google-message")
        .putAttributes("eventType", "OBJECT_FINALIZE")
        .putAttributes("payloadFormat", "JSON_API_V1")
        .putAttributes("bucketId", "pending-bucket")
        .putAttributes("objectId", key)
        .putAttributes("objectGeneration", "9007199254740993")
        .setData(
            ByteString.copyFromUtf8(
                "{\"bucket\":\"pending-bucket\",\"name\":\""
                    + key
                    + "\",\"generation\":\"9007199254740993\",\"timeCreated\":\"2026-10-08T12:00:00.123456789Z\"}"))
        .build();
  }
}
