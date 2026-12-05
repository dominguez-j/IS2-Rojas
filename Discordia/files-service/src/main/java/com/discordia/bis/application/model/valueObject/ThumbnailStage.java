package com.discordia.bis.application.model.valueObject;

/** Punto del flujo que requiere autorizar estado bajo el control del upload. */
public enum ThumbnailStage {
  /** Consulta previa a recuperación de un destino existente. */
  PREPARE,
  /** Única renovación antes de consumir ImageKit. */
  TRANSFORM,
  /** Registro de intención antes de crear el destino en GCS. */
  WRITE
}
