package com.discordia.server.domain.model;

/** Ciclo de vida de un emoji personalizado mientras el servicio de imágenes valida su archivo. */
public enum EmojiStatus {
  /** Esperando el archivo o su validación; ya ocupa un lugar del servidor. */
  PENDING,
  /** Aprobado y copiado al bucket validado. */
  AVAILABLE,
  /** El servicio de imágenes rechazó el archivo. */
  REJECTED,
  /** El archivo no llegó antes de que venciera la URL de carga. */
  EXPIRED
}
