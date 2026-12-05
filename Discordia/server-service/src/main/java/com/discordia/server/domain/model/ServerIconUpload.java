package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Un intento de cargar el ícono de un servidor. Nace pendiente, con el recorte con el que se va a
 * mostrar; el resultado del servicio de imágenes lo aprueba o lo rechaza, y si el archivo no llega
 * a tiempo vence. Un aprobado puede ser el ícono vigente del servidor ({@code selected}); cuando
 * deja de serlo pasa a descartado y sus archivos se borran.
 *
 * <p>Cada intento tiene su propio {@code uploadId}, así un ícono nuevo no pisa al vigente hasta que
 * se aprueba, y un resultado que llega tarde nunca reemplaza a uno más nuevo.
 */
public record ServerIconUpload(
    UUID uploadId,
    UUID serverId,
    ServerIconStatus status,
    boolean selected,
    String contentType,
    long sizeBytes,
    IconCrop crop,
    String imageObject,
    ServerIconThumbnailState thumbnailState,
    String thumbnailObject,
    String rejectionReason,
    Instant uploadExpiresAt,
    String createdBy,
    Instant createdAt) {

  private static final int MAX_REASON_LENGTH = 200;

  public static ServerIconUpload pending(
      UUID uploadId,
      UUID serverId,
      ServerIconUploadRequest request,
      IconCrop crop,
      String actorUsername,
      Instant now,
      Instant uploadExpiresAt) {
    return new ServerIconUpload(
        uploadId,
        serverId,
        ServerIconStatus.PENDING,
        false,
        request.contentType(),
        request.sizeBytes(),
        crop,
        null,
        ServerIconThumbnailState.PENDING,
        null,
        null,
        uploadExpiresAt,
        new Username(actorUsername).value(),
        now);
  }

  public boolean isPending() {
    return status == ServerIconStatus.PENDING;
  }

  /** Es el ícono que se muestra: aprobado y seleccionado. */
  public boolean isCurrent() {
    return status == ServerIconStatus.APPROVED && selected;
  }

  /** Más nuevo que {@code other}: decide cuál gana si se aprueban fuera de orden. */
  public boolean isNewerThan(ServerIconUpload other) {
    int byTime = createdAt.compareTo(other.createdAt);
    return byTime != 0 ? byTime > 0 : uploadId.compareTo(other.uploadId) > 0;
  }

  /** Aprobado y elegido como ícono vigente. */
  public ServerIconUpload approveAndSelect(
      String validatedObject, String validatedType, long size) {
    return with(ServerIconStatus.APPROVED, true, validatedObject, validatedType, size, null);
  }

  /** Aprobado, pero ya hay un ícono más nuevo: no se muestra y sus archivos se borran. */
  public ServerIconUpload approveOutdated(String validatedObject, String validatedType, long size) {
    return with(ServerIconStatus.DISCARDED, false, validatedObject, validatedType, size, null);
  }

  public ServerIconUpload reject(String reason) {
    String trimmed = reason == null || reason.isBlank() ? "REJECTED" : reason.trim();
    return with(
        ServerIconStatus.REJECTED,
        false,
        null,
        contentType,
        sizeBytes,
        trimmed.length() > MAX_REASON_LENGTH ? trimmed.substring(0, MAX_REASON_LENGTH) : trimmed);
  }

  public ServerIconUpload expire() {
    return with(ServerIconStatus.EXPIRED, false, null, contentType, sizeBytes, null);
  }

  public ServerIconUpload cancel() {
    return with(ServerIconStatus.CANCELLED, false, null, contentType, sizeBytes, null);
  }

  /** Deja de ser el vigente (lo reemplazaron o lo quitaron); conserva la imagen hasta su baja. */
  public ServerIconUpload discard() {
    return with(
        ServerIconStatus.DISCARDED, false, imageObject, contentType, sizeBytes, rejectionReason);
  }

  public ServerIconUpload withCrop(IconCrop nextCrop) {
    return new ServerIconUpload(
        uploadId,
        serverId,
        status,
        selected,
        contentType,
        sizeBytes,
        nextCrop,
        imageObject,
        thumbnailState,
        thumbnailObject,
        rejectionReason,
        uploadExpiresAt,
        createdBy,
        createdAt);
  }

  /** Resultado de la miniatura; repetirlo no cambia nada. */
  public ServerIconUpload withThumbnail(boolean available, String object) {
    return new ServerIconUpload(
        uploadId,
        serverId,
        status,
        selected,
        contentType,
        sizeBytes,
        crop,
        imageObject,
        available ? ServerIconThumbnailState.AVAILABLE : ServerIconThumbnailState.FAILED,
        available ? object : null,
        rejectionReason,
        uploadExpiresAt,
        createdBy,
        createdAt);
  }

  public boolean hasThumbnail() {
    return thumbnailState == ServerIconThumbnailState.AVAILABLE && thumbnailObject != null;
  }

  private ServerIconUpload with(
      ServerIconStatus nextStatus,
      boolean nextSelected,
      String nextObject,
      String nextType,
      long nextSize,
      String nextReason) {
    return new ServerIconUpload(
        uploadId,
        serverId,
        nextStatus,
        nextSelected,
        nextType,
        nextSize,
        crop,
        nextObject,
        thumbnailState,
        thumbnailObject,
        nextReason,
        uploadExpiresAt,
        createdBy,
        createdAt);
  }
}
