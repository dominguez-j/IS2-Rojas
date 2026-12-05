package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.emoji.EmojiNameInvalidException;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Emoji personalizado de un servidor. Nace pendiente y el resultado del servicio de imágenes lo
 * vuelve disponible o rechazado; si el archivo no llega a tiempo, vence. Eliminarlo es lógico: deja
 * de estar disponible para contenido nuevo, pero se conserva para que los mensajes históricos lo
 * sigan mostrando.
 */
public record ServerEmoji(
    UUID emojiId,
    UUID serverId,
    String name,
    EmojiStatus status,
    String contentType,
    long sizeBytes,
    String imageObject,
    String rejectionReason,
    Instant uploadExpiresAt,
    String createdBy,
    Instant createdAt,
    String deletedBy,
    Instant deletedAt) {

  public static final int MIN_NAME_LENGTH = 2;
  public static final int MAX_NAME_LENGTH = 32;
  private static final int MAX_REASON_LENGTH = 200;

  /** El nombre viaja en el texto del mensaje como {@code :nombre:}, así que no admite espacios. */
  private static final Pattern NAME_PATTERN =
      Pattern.compile("^[A-Za-z0-9_]{" + MIN_NAME_LENGTH + "," + MAX_NAME_LENGTH + "}$");

  public static ServerEmoji pending(
      UUID emojiId,
      UUID serverId,
      String name,
      EmojiUpload upload,
      String actorUsername,
      Instant now,
      Instant uploadExpiresAt) {
    return new ServerEmoji(
        emojiId,
        serverId,
        validName(name),
        EmojiStatus.PENDING,
        upload.contentType(),
        upload.sizeBytes(),
        null,
        null,
        uploadExpiresAt,
        new Username(actorUsername).value(),
        now,
        null,
        null);
  }

  public static String validName(String name) {
    String trimmed = name == null ? "" : name.trim();
    if (!NAME_PATTERN.matcher(trimmed).matches()) {
      throw new EmojiNameInvalidException(
          "Emoji name must have between "
              + MIN_NAME_LENGTH
              + " and "
              + MAX_NAME_LENGTH
              + " letters, numbers or underscores");
    }
    return trimmed;
  }

  public boolean isPending() {
    return status == EmojiStatus.PENDING;
  }

  /** Se puede usar en contenido nuevo: aprobado y no eliminado. */
  public boolean isAvailable() {
    return status == EmojiStatus.AVAILABLE && deletedAt == null;
  }

  /** Ocupa un lugar de la capacidad: pendiente o disponible. */
  public boolean occupiesSlot() {
    return isPending() || isAvailable();
  }

  /** Tiene imagen validada: disponible o eliminado después de haberlo estado. */
  public boolean hasImage() {
    return imageObject != null;
  }

  /** Aprobado por el servicio de imágenes, con el tipo y tamaño que midió sobre los bytes. */
  public ServerEmoji approve(String validatedObject, String validatedType, long validatedSize) {
    return withStatus(
        EmojiStatus.AVAILABLE,
        validatedObject,
        validatedType,
        validatedSize,
        null,
        deletedBy,
        deletedAt);
  }

  public ServerEmoji reject(String reason) {
    String trimmed = reason == null || reason.isBlank() ? "REJECTED" : reason.trim();
    return withStatus(
        EmojiStatus.REJECTED,
        null,
        contentType,
        sizeBytes,
        trimmed.length() > MAX_REASON_LENGTH ? trimmed.substring(0, MAX_REASON_LENGTH) : trimmed,
        deletedBy,
        deletedAt);
  }

  public ServerEmoji expire() {
    return withStatus(
        EmojiStatus.EXPIRED, null, contentType, sizeBytes, null, deletedBy, deletedAt);
  }

  public ServerEmoji delete(String actorUsername, Instant now) {
    return withStatus(
        status,
        imageObject,
        contentType,
        sizeBytes,
        rejectionReason,
        new Username(actorUsername).value(),
        now);
  }

  private ServerEmoji withStatus(
      EmojiStatus nextStatus,
      String nextObject,
      String nextType,
      long nextSize,
      String nextReason,
      String nextDeletedBy,
      Instant nextDeletedAt) {
    return new ServerEmoji(
        emojiId,
        serverId,
        name,
        nextStatus,
        nextType,
        nextSize,
        nextObject,
        nextReason,
        uploadExpiresAt,
        createdBy,
        createdAt,
        nextDeletedBy,
        nextDeletedAt);
  }
}
