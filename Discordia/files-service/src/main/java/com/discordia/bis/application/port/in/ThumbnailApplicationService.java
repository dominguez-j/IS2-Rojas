package com.discordia.bis.application.port.in;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.PollingRegistrationResult;
import java.time.Duration;
import java.util.UUID;

/** Fachada del flujo de miniaturas; delega sin hilos ni transacciones adicionales. */
public interface ThumbnailApplicationService {
  /**
   * Solicita publicar la señal tras el commit que admite la miniatura.
   *
   * @param taskId identidad de la tarea
   * @throws java.util.NoSuchElementException si el modo está desactivado
   */
  void wakeThumbnail(UUID taskId);

  /**
   * Ejecuta la entrega por identidad con capacidad ya reservada.
   *
   * @param taskId identidad de la tarea
   * @throws RuntimeException si falla la ejecución o la confirmación de una señal diferida
   */
  void executeThumbnail(UUID taskId);

  /**
   * Programa el respaldo de tareas de miniatura ya admitidas.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el modo está desactivado
   */
  PollingRegistrationResult startThumbnailRecovery();

  /**
   * @param claim reclamo válido de miniatura; procesa fuera de transacción larga y registra
   *     resultado/fallo; falla ante persistencia no recuperable
   */
  void execute(TaskClaim claim);

  /**
   * @param period demora positiva entre comprobaciones; requiere recuperación habilitada
   * @return registro abierto del barrido de admisión; no ejecuta generaciones
   */
  PollingRegistrationResult startMissingThumbnailRecovery(Duration period);
}
