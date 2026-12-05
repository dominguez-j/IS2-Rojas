package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.policy.ValidationCoordinationPolicy;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.util.UUID;

public record Promotion(
    UUID promotionId,
    UUID uploadId,
    String destinationBucket,
    String destinationObject,
    Long destinationGeneration,
    PromotionState state,
    Instant createdAt,
    UploadControl uploadControl) {
  /**
   * @param destination versión que devolvió GCS
   * @param cancelled si el intento tiene una baja admitida
   * @return copia registrada, sin reabrir una promoción CLEANED después de la baja
   */
  public Promotion recordCopy(ObjectVersion destination, boolean cancelled) {
    if (state == PromotionState.CLEANED && cancelled) return this;
    ValidationCoordinationPolicy.requireCopy(this, destination);
    return new Promotion(
        promotionId,
        uploadId,
        destinationBucket,
        destinationObject,
        destination.generation(),
        PromotionState.COPIED,
        createdAt,
        uploadControl);
  }
}
