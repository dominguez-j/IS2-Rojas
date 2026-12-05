package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Familia interna y durable de ubicaciones a limpiar, incluidas las que aún no existen. Solo admite
 * las claves del tipo de carga: la pendiente, la copia aprobada y, si el tipo la genera, la
 * miniatura.
 */
public record DeletionWork(
    UUID deletionId, UUID uploadId, UploadKind kind, List<ObjectLocation> locations) {
  public DeletionWork {
    if (deletionId == null
        || uploadId == null
        || kind == null
        || locations == null
        || locations.isEmpty()
        || locations.stream().anyMatch(Objects::isNull)) throw new InvalidDeletionRequest();
    locations = locations.stream().distinct().toList();
    String pending = kind.pendingObject(uploadId);
    String approved = kind.validatedObject(uploadId);
    String thumbnail = kind.hasThumbnail() ? ThumbnailJob.destinationObject(uploadId) : approved;
    if (locations.stream()
        .anyMatch(
            location ->
                !location.object().equals(pending)
                    && !location.object().equals(approved)
                    && !location.object().equals(thumbnail))) throw new InvalidDeletionRequest();
  }

  public String pendingObject() {
    return kind.pendingObject(uploadId);
  }

  public String destinationObject() {
    return kind.validatedObject(uploadId);
  }

  public boolean requiresProvenance(ObjectLocation location) {
    return location.object().equals(destinationObject())
        || (kind.hasThumbnail()
            && location.object().equals(ThumbnailJob.destinationObject(uploadId)));
  }
}
