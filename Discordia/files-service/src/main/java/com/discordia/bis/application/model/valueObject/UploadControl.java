package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.policy.ValidationCoordinationPolicy;
import com.discordia.bis.domain.model.ImageUpload;
import java.time.Instant;
import java.util.UUID;

public record UploadControl(
    UUID uploadId,
    String sourceBucket,
    String sourceObject,
    Long sourceGeneration,
    Instant deletionRequestedAt,
    Instant createdAt) {
  /**
   * @return si la cancelación ya fue admitida para este intento
   */
  public boolean cancelled() {
    return deletionRequestedAt != null;
  }

  /**
   * @param upload origen recibido; permite generación posterior solo para una carga cancelada
   * @throws MessageConflict si contradice el origen durable
   */
  public void requireSource(ImageUpload upload) {
    ValidationCoordinationPolicy.requireSource(this, upload);
  }
}
