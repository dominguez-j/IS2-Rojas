package com.discordia.bis.application.model.valueObject;

/**
 * Resultado de ejecutar una tarea de baja o reconciliación reclamada. No describe la admisión del
 * mensaje de baja ni el estado de publicación de su confirmación.
 */
public enum DeletionProgress {
  /**
   * Se comprobaron los marcadores permanentes, se limpiaron las versiones autorizadas y se aplicó
   * el cierre durable con el token vigente. La confirmación se publica por outbox aparte; este
   * valor no acredita su recepción ni la purga de versiones retenidas por el proveedor.
   */
  COMPLETED,
  /**
   * La ejecución encontró un fallo técnico e intentó registrarlo en la base. La persistencia decide
   * si programa otro intento con backoff o conserva el ciclo agotado al quinto fallo. Este valor no
   * garantiza un nuevo intento automático ni que el registro del fallo se haya aplicado si la
   * reserva dejó de ser válida; el poller no reintenta en memoria.
   */
  RETRY,
  /**
   * El reclamo no permite continuar: la consulta no encontró trabajo autorizado o no se pudo
   * renovar la reserva o aplicar el cierre con su token. No se confirma una baja exitosa. Puede
   * haber efectos GCS previos a perder la reserva; este valor no los revierte ni afirma que el
   * archivo siga presente.
   */
  STALE
}
