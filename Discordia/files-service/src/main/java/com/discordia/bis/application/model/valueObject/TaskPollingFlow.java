package com.discordia.bis.application.model.valueObject;

/** Identidad estable del flujo que reclama un lote de tareas. */
public enum TaskPollingFlow {
  VALIDATION,
  DELETION,
  OUTBOX,
  THUMBNAIL_GENERATION,
  THUMBNAIL_RECOVERY
}
