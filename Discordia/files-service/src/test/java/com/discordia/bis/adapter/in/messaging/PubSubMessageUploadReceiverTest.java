package com.discordia.bis.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.service.MessageUploadAdapterService;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import com.google.cloud.pubsub.v1.AckReplyConsumer;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import org.junit.jupiter.api.Test;

class PubSubMessageUploadReceiverTest {
  private static final String KEY = "dm-files/d5b17bed-3614-4a05-a87e-0ba05959eaea";
  private final MessageUploadAdapterService service = mock(MessageUploadAdapterService.class);
  private final AckReplyConsumer consumer = mock(AckReplyConsumer.class);

  @Test
  void acknowledgesOnlyAfterConfirmationReturns() {
    when(service.confirm(any())).thenReturn(MessageUploadConfirmationResult.CONFIRMED);

    receiver().receiveMessage(event("message-files", "42"), consumer);

    var order = inOrder(service, consumer);
    order.verify(service).confirm(any());
    order.verify(consumer).ack();
    verify(consumer, never()).nack();
  }

  @Test
  void requestsRedeliveryWhenCommitFails() {
    when(service.confirm(any())).thenThrow(mock(PersistenceFailure.class));

    receiver().receiveMessage(event("message-files", "42"), consumer);

    verify(consumer).nack();
    verify(consumer, never()).ack();
  }

  @Test
  void acknowledgesForeignBucketAndInconsistentGenerationWithoutChangingState() {
    var receiver = receiver();
    receiver.receiveMessage(event("foreign", "42"), consumer);
    receiver.receiveMessage(event("message-files", "43"), consumer);

    verifyNoInteractions(service);
    verify(consumer, times(2)).ack();
  }

  @Test
  void acknowledgesAttachmentFenceWithoutConfirmingOrSchedulingItsGeneration() {
    var source = event("message-files", "42");
    var payload =
        source
            .getData()
            .toStringUtf8()
            .replace(
                "\"size\":\"25\"",
                """
                "size":"0",
                "contentType":"%s",
                "metadata":{"bis-upload-id":"%s","bis-kind":"message-attachment"}
                """
                    .formatted(ContractVault.DELETION_MARKER_CONTENT_TYPE, KEY.substring(9))
                    .strip());
    var marker = source.toBuilder().setData(ByteString.copyFromUtf8(payload)).build();
    assertThat(decoder().decode(marker)).isEmpty();
    receiver().receiveMessage(marker, consumer);

    verifyNoInteractions(service);
    verify(consumer).ack();
  }

  private PubSubMessageUploadReceiver receiver() {
    return new PubSubMessageUploadReceiver(decoder(), service);
  }

  private static MessageUploadEventDecoder decoder() {
    var config = mock(ConfigVault.class);
    when(config.messageUploadBucket()).thenReturn("message-files");
    return new MessageUploadEventDecoder(config);
  }

  private static PubsubMessage event(String bucket, String attributeGeneration) {
    return PubsubMessage.newBuilder()
        .setMessageId("123")
        .putAttributes("eventType", "OBJECT_FINALIZE")
        .putAttributes("payloadFormat", "JSON_API_V1")
        .putAttributes("bucketId", bucket)
        .putAttributes("objectId", KEY)
        .putAttributes("objectGeneration", attributeGeneration)
        .setData(
            ByteString.copyFromUtf8(
                """
                {
                  "bucket":"%s",
                  "name":"%s",
                  "generation":"42",
                  "size":"25",
                  "timeCreated":"2026-11-15T03:00:00Z"
                }
                """
                    .formatted(bucket, KEY)))
        .build();
  }
}
