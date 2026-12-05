package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.port.out.ValidationTaskCodec;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Traduce datos internos de tareas; no representa un mensaje público. */
@Component
public final class ValidationTaskCodecImpl implements ValidationTaskCodec {
  private final JsonMapper json = JsonMapper.builder().build();

  private record Payload(
      UUID uploadId,
      String bucket,
      String object,
      long generation,
      String uploadedAt,
      String messageId) {}

  @Override
  public String encode(ValidateImage input) {
    var source = input.upload().source();
    return json.writeValueAsString(
        new Payload(
            input.upload().id(),
            source.bucket(),
            source.object(),
            source.generation(),
            input.uploadedAt().toString(),
            input.messageId()));
  }

  @Override
  public ValidateImage decode(String payload) {
    try {
      var value = json.readValue(payload, Payload.class);
      return new ValidateImage(
          new ImageUpload(
              value.uploadId(),
              new ObjectVersion(value.bucket(), value.object(), value.generation())),
          Instant.parse(value.uploadedAt()),
          value.messageId());
    } catch (RuntimeException failure) {
      throw new MessageConflict();
    }
  }
}
