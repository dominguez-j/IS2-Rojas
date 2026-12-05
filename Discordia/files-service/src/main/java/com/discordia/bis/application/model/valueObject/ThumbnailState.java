package com.discordia.bis.application.model.valueObject;

/** Progreso durable del derivado; no sustituye el reclamo de worker_task. */
public enum ThumbnailState {
  /** Admitida y pendiente de transformación. */
  PENDING,
  /** Existe intención durable de escritura; el efecto GCS puede ser incierto. */
  WRITING,
  /** Salida comprobada y resultado terminal registrado. */
  AVAILABLE,
  /** Fallo definitivo; no se reactiva automáticamente. */
  FAILED,
  /** Cancelación del upload, sin evento de disponibilidad o fallo. */
  CANCELLED
}
