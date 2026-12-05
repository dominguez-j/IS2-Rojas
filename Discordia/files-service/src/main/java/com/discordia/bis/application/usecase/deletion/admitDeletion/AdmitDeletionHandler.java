package com.discordia.bis.application.usecase.deletion.admitDeletion;

import com.discordia.bis.application.result.DeletionAdmissionResult;

/** Admisión durable de baja, sin GCS. */
public interface AdmitDeletionHandler {
  /**
   * Guarda cancelación, obligación, recibo y tarea antes de ACK; duplicados no reinician intentos.
   *
   * @param command entrada validada de la operación, no nula
   * @return resultado de admisión
   */
  DeletionAdmissionResult handle(AdmitDeletion command);
}
