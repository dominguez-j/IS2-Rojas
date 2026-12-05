package com.discordia.server.domain.model;

/** Estado de la miniatura que genera el servicio de imágenes para un ícono aprobado. */
public enum ServerIconThumbnailState {
  /** Todavía no llegó el resultado (o el ícono no está aprobado). */
  PENDING,
  /** Hay miniatura en el bucket validado. */
  AVAILABLE,
  /** El servicio de imágenes no pudo generarla; se muestra el original. */
  FAILED
}
