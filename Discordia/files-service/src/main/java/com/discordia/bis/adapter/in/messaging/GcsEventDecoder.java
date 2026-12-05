package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.exception.MalformedGcsEvent;
import com.discordia.bis.adapter.out.logging.PubSubDiagnosticLog;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.pubsub.v1.PubsubMessage;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class GcsEventDecoder {
  private final JsonMapper json;
  private final String pendingBucket;

  @Autowired
  public GcsEventDecoder(ConfigVault config) {
    this(
        JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build(),
        config.pendingBucket());
  }

  public Optional<ValidateImage> decode(PubsubMessage message) {
    var attributes = message.getAttributesMap();
    if (!ContractVault.GCS_FINALIZE_EVENT_TYPE.equals(attributes.get("eventType"))) {
      PubSubDiagnosticLog.ignored(message, "UNSUPPORTED_EVENT_TYPE");
      return Optional.empty();
    }
    if (!pendingBucket.equals(attributes.get("bucketId"))) {
      PubSubDiagnosticLog.ignored(message, "UNEXPECTED_BUCKET");
      return Optional.empty();
    }
    try {
      var metadata = GcsFinalizeMetadata.decode(json, message, pendingBucket);
      var source = metadata.object();
      var object = source.object();
      var kind = UploadKind.ofPendingObject(object).orElseThrow(MalformedGcsEvent::new);
      return Optional.of(
          new ValidateImage(
              new ImageUpload(kind.uploadIdOf(object).orElseThrow(), source),
              metadata.createdAt(),
              message.getMessageId()));
    } catch (RuntimeException failure) {
      throw new MalformedGcsEvent(failure);
    }
  }
}
