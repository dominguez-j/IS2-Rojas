package com.discordia.bis.application.model.valueObject;

/**
 * Estado de una fila promotion que registra un intento de copia, no la existencia actual de una
 * imagen. Los nombres coinciden con los CHECK de PostgreSQL y se persisten sin ordinales.
 */
public enum PromotionState {
  /**
   * Se autorizó la copia y se guardó la fila antes de GCS, pero no se confirmó su generación en
   * PostgreSQL. Puede existir una copia GCS si se perdió la respuesta o falló el registro
   * posterior.
   */
  UNCERTAIN,

  /**
   * Se registró la generación de destino y se comprobó que coincide con la promoción autorizada. No
   * significa que el resultado de validación o su publicación ya estén consolidados.
   */
  COPIED,

  /**
   * Estado admitido por el esquema para una copia cuyo desenlace se conoce como no realizada. El
   * flujo actual no asigna este estado; no se deduce por timeout ni se usa para fallos inciertos.
   */
  NOT_COPIED,

  /**
   * La baja consolidada resolvió esta promoción tras limpiar las versiones autorizadas y comprobar
   * los marcadores. Una respuesta tardía no debe cambiarla de nuevo a COPIED.
   */
  CLEANED
}
