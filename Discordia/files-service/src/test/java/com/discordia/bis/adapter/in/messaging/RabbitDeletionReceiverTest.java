package com.discordia.bis.adapter.in.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.rabbitmq.client.Channel;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

class RabbitDeletionReceiverTest {
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private final UUID upload = UUID.randomUUID();
  private final UUID event = UUID.randomUUID();
  private final UUID deletion = UUID.randomUUID();
  private final DeletionMessageDecoder decoder = new DeletionMessageDecoder(json);

  @Test
  void decoderPreservesLongGenerationsAndRejectsInvalidGrouping() {
    var fields = payload();
    var request = decoder.decode(json.writeValueAsBytes(fields), DeletionContract.AVATAR);
    assertThat(request.uploadId()).isEqualTo(upload);
    fields.put(
        "objects",
        List.of(
            Map.of(
                "bucket",
                "foreign",
                "object",
                new StringBuilder("pending/").append(upload).toString(),
                "generation",
                1)));
    assertThatThrownBy(
            () -> decoder.decode(json.writeValueAsBytes(fields), DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);
    Map<String, Object> finalFields = payload();
    finalFields.put("request_no", 1.5);
    assertThatThrownBy(
            () -> decoder.decode(json.writeValueAsBytes(finalFields), DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);
  }

  @Test
  void validAdmissionHappensBeforeAckAndDuplicateIsAlsoAcknowledged() throws Exception {
    var service = mock(ImageDeletionAdapterService.class);
    var channel = mock(Channel.class);
    var receiver = new RabbitDeletionReceiver(decoder, service);
    receiver.receive(message(json.writeValueAsBytes(payload())), channel);
    var order = inOrder(service, channel);
    order.verify(service).admit(any());
    order.verify(channel).basicAck(42, false);
  }

  @Test
  void malformedAndConflictingMessagesAreDeadLettered() throws Exception {
    var service = mock(ImageDeletionAdapterService.class);
    var channel = mock(Channel.class);
    var receiver = new RabbitDeletionReceiver(decoder, service);
    receiver.receive(message("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8)), channel);
    verifyNoInteractions(service);
    verify(channel).basicReject(42, false);
    reset(channel);
    when(service.admit(any())).thenThrow(new MessageConflict());
    receiver.receive(message(json.writeValueAsBytes(payload())), channel);
    verify(channel).basicReject(42, false);
  }

  @Test
  void databaseFailureRequeuesAndDoesNotAck() throws Exception {
    var service = mock(ImageDeletionAdapterService.class);
    var channel = mock(Channel.class);
    when(service.admit(any())).thenThrow(new IllegalStateException("safe"));
    new RabbitDeletionReceiver(decoder, service)
        .receive(message(json.writeValueAsBytes(payload())), channel);
    verify(channel).basicNack(42, false, true);
    verify(channel).abort();
    verify(channel, never()).basicAck(anyLong(), anyBoolean());
  }

  @Test
  void oversizedDuplicateFieldsAndOffsetTimesAreRejected() {
    assertThatThrownBy(() -> decoder.decode(new byte[65537], DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);
    assertThatThrownBy(
            () ->
                decoder.decode(
                    "{\"event_type\":\"a\",\"event_type\":\"b\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);
    var fields = payload();
    fields.put("not_before", "2026-10-10T12:00:00+01:00");
    assertThatThrownBy(
            () -> decoder.decode(json.writeValueAsBytes(fields), DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);
  }

  @Test
  void emojiQueueAdmitsOnlyEmojiRequestsAndTagsThemWithTheirKind() throws Exception {
    var fields = payload();
    fields.put("event_type", "EmojiObjectsDeletionRequested.v1");
    var body = json.writeValueAsBytes(fields);
    assertThat(decoder.decode(body, DeletionContract.EMOJI).kind()).isEqualTo(UploadKind.EMOJI);
    assertThatThrownBy(() -> decoder.decode(body, DeletionContract.AVATAR))
        .isInstanceOf(InvalidDeletionRequest.class);

    var service = mock(ImageDeletionAdapterService.class);
    var channel = mock(Channel.class);
    var receiver = new RabbitDeletionReceiver(decoder, service);
    receiver.receiveEmoji(message(body), channel);
    verify(service).admit(argThat(request -> request.kind() == UploadKind.EMOJI));
    verify(channel).basicAck(42, false);

    reset(service, channel);
    receiver.receiveEmoji(message(json.writeValueAsBytes(payload())), channel);
    verifyNoInteractions(service);
    verify(channel).basicReject(42, false);
  }

  private Map<String, Object> payload() {
    var fields = new HashMap<String, Object>();
    fields.put("event_id", event.toString());
    fields.put("event_type", "AvatarObjectsDeletionRequested.v3");
    fields.put("deletion_id", deletion.toString());
    fields.put("request_no", 1);
    fields.put("upload_id", upload.toString());
    fields.put("reason", "REMOVED");
    fields.put("not_before", Instant.now().toString());
    return fields;
  }

  private Message message(byte[] body) {
    var p = new MessageProperties();
    p.setDeliveryTag(42);
    return new Message(body, p);
  }
}
