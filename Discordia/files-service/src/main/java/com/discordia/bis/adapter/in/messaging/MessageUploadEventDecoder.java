package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.exception.MalformedGcsEvent;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.google.pubsub.v1.PubsubMessage;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class MessageUploadEventDecoder {
  private static final String UUID_TEXT =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
  private static final Pattern RESERVED_KEY =
      Pattern.compile("(?:dm-files/|server-files/" + UUID_TEXT + "/)" + UUID_TEXT);

  private final ConfigVault config;
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  public Optional<MessageUploadFinalization> decode(PubsubMessage message) {
    var bucket = config.messageUploadBucket();
    if (!ContractVault.GCS_FINALIZE_EVENT_TYPE.equals(message.getAttributesMap().get("eventType"))
        || !bucket.equals(message.getAttributesMap().get("bucketId"))) {
      return Optional.empty();
    }
    var metadata = GcsFinalizeMetadata.decode(json, message, bucket);
    var key = metadata.object().object();
    if (!RESERVED_KEY.matcher(key).matches() || isAttachmentFence(metadata, key))
      return Optional.empty();
    try {
      return Optional.of(
          new MessageUploadFinalization(
              metadata.object(), metadata.sizeBytes(), metadata.createdAt()));
    } catch (IllegalArgumentException failure) {
      throw new MalformedGcsEvent(failure);
    }
  }

  private static boolean isAttachmentFence(GcsFinalizeMetadata metadata, String key) {
    var payload = metadata.json();
    var tags = payload.path("metadata");
    return "0".equals(payload.path("size").asString())
        && ContractVault.DELETION_MARKER_CONTENT_TYPE.equals(payload.path("contentType").asString())
        && ContractVault.ATTACHMENT_FENCE_KIND.equals(
            tags.path(ContractVault.ATTACHMENT_FENCE_KIND_KEY).asString())
        && key.substring(key.lastIndexOf('/') + 1)
            .equals(tags.path(ContractVault.ATTACHMENT_FENCE_UPLOAD_KEY).asString());
  }
}
