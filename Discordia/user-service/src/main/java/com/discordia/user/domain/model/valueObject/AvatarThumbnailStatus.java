package com.discordia.user.domain.model.valueObject;

/** Estado terminal de la miniatura; INVALIDATED conserva la auditoría y nunca se sirve. */
public enum AvatarThumbnailStatus {
  /** Miniatura generada y disponible en GCS. */
  AVAILABLE,
  /** Fallo terminal de generación sin salida servible. */
  FAILED,
  /** Resultado que ya no puede servirse por baja, reemplazo o rechazo del original. */
  INVALIDATED
}
