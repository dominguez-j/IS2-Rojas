package com.discordia.bis.application.usecase.task.pollTasks;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskPollingFlow;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import java.util.function.Consumer;

/** Coordina un lote durable con capacidad local, sin abrir transacciones alrededor del trabajo. */
public interface PollTasksUseCase {
  /**
   * Reserva antes de reclamar y devuelve permisos sobrantes/fallidos.
   *
   * @param flow identidad del flujo para diagnóstico
   * @param executor capacidad local del flujo
   * @param claims operación que reclama como máximo la capacidad indicada
   * @param execute operación del flujo que procesa cada reclamo fuera del hilo periódico
   * @param owner identidad estable de este poller
   * @param lease reserva durable positiva
   */
  void handle(
      TaskPollingFlow flow,
      TaskExecutor executor,
      ClaimBatch claims,
      Consumer<TaskClaim> execute,
      String owner,
      Duration lease);

  /** Reclama un lote durable; no ejecuta GCS ni broker. */
  @FunctionalInterface
  interface ClaimBatch {
    /**
     * @param capacity máximo positivo respaldado por permisos locales
     * @param owner identidad no vacía del poller
     * @param lease duración positiva de reserva
     * @return lote no nulo, posiblemente vacío, de tamaño no mayor que capacity
     */
    TaskClaimsResult claim(int capacity, String owner, Duration lease);
  }
}
