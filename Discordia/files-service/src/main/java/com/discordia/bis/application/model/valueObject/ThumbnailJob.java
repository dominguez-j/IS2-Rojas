package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import lombok.Builder;

/**
 * Una miniatura por upload, con identidad de resultado estable y transiciones irreversibles. El
 * tipo de carga se deduce del original pendiente; solo los tipos con miniatura (avatar e ícono de
 * servidor) pueden tener una, y su fuente es la copia aprobada de ese mismo tipo.
 */
@Builder(toBuilder = true)
public record ThumbnailJob(
    UUID uploadId,
    UUID eventId,
    ObjectVersion original,
    ObjectVersion source,
    boolean animated,
    ThumbnailRecipe recipe,
    ThumbnailState state,
    Optional<ThumbnailOutput> output,
    Optional<String> reason,
    Optional<Instant> completedAt) {
  public ThumbnailJob {
    if (uploadId == null
        || eventId == null
        || original == null
        || source == null
        || recipe == null
        || state == null
        || output == null
        || reason == null
        || completedAt == null
        || !matchesKind(uploadId, original, source)) throw new InvalidThumbnail();
    boolean terminal =
        state == ThumbnailState.AVAILABLE
            || state == ThumbnailState.FAILED
            || state == ThumbnailState.CANCELLED;
    if (terminal != completedAt.isPresent()
        || (state == ThumbnailState.AVAILABLE) != output.isPresent()
        || (state == ThumbnailState.FAILED) != reason.isPresent()) throw new InvalidThumbnail();
    if (output.isPresent()
        && (!output.orElseThrow().version().bucket().equals(source.bucket())
            || !output.orElseThrow().version().object().equals(destinationObject(uploadId))
            || output.orElseThrow().sizeBytes() > recipe.maxBytes()
            || output.orElseThrow().width() > recipe.maxDimension()
            || output.orElseThrow().height() > recipe.maxDimension())) throw new InvalidThumbnail();
    completedAt = completedAt.map(time -> time.truncatedTo(ChronoUnit.MICROS));
  }

  private static boolean matchesKind(UUID uploadId, ObjectVersion original, ObjectVersion source) {
    return UploadKind.ofPendingObject(original.object())
        .filter(UploadKind::hasThumbnail)
        .filter(kind -> original.object().equals(kind.pendingObject(uploadId)))
        .filter(kind -> source.object().equals(kind.validatedObject(uploadId)))
        .isPresent();
  }

  /**
   * Tipo de carga de la miniatura; decide el contrato con el que se publica el resultado.
   *
   * @return tipo deducido del original, siempre uno con miniatura
   */
  public UploadKind kind() {
    return UploadKind.ofPendingObject(original.object()).orElseThrow(InvalidThumbnail::new);
  }

  public static String destinationObject(UUID uploadId) {
    return "thumbnails/" + uploadId + ".webp";
  }

  public String destinationObject() {
    return destinationObject(uploadId);
  }

  public String taskKey() {
    return "thumbnail:" + uploadId;
  }

  public boolean terminal() {
    return completedAt.isPresent();
  }

  public void requireClaim(WorkerTask task, TaskClaim claim) {
    if (claim.kind() != TaskKind.GENERATE_THUMBNAIL
        || task.kind() != TaskKind.GENERATE_THUMBNAIL
        || !taskKey().equals(task.taskKey())
        || !task.payload().equals(claim.payload())) throw new MessageConflict();
  }

  public ThumbnailJob writing() {
    requireActive();
    return toBuilder().state(ThumbnailState.WRITING).build();
  }

  public ThumbnailJob available(ThumbnailOutput result, Instant at) {
    requireActive();
    return toBuilder()
        .state(ThumbnailState.AVAILABLE)
        .output(Optional.of(result))
        .completedAt(Optional.of(at))
        .build();
  }

  public ThumbnailJob failed(String failure, Instant at) {
    requireActive();
    if (failure == null || failure.isBlank()) throw new InvalidThumbnail();
    return toBuilder()
        .state(ThumbnailState.FAILED)
        .reason(Optional.of(failure))
        .completedAt(Optional.of(at))
        .build();
  }

  public ThumbnailJob cancelled(Instant at) {
    requireActive();
    return toBuilder().state(ThumbnailState.CANCELLED).completedAt(Optional.of(at)).build();
  }

  private void requireActive() {
    if (terminal()) throw new InvalidThumbnail();
  }
}
