package com.discordia.bis.application.usecase.deletion.admitKnownReconciliation;

import java.util.UUID;

/** Admite la reconciliación de una copia tardía registrada para una carga cancelada. */
public interface AdmitKnownReconciliationUseCase {
  /**
   * Inspecciona la obligación ya admitida en la transacción que registra la copia. Admite trabajo
   * solo si la baja sigue activa y carece de una tarea del ciclo.
   *
   * @param uploadId identidad de la carga cancelada, bloqueada por el llamador
   * @throws RuntimeException si falla la persistencia de la unidad atómica
   */
  void handle(UUID uploadId);
}
