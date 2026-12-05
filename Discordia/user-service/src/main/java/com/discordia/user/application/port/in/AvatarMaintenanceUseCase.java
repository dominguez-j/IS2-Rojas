package com.discordia.user.application.port.in;

/**
 * Coordina los dos trabajos programados del flujo de avatar: vencer cargas sin confirmación y
 * solicitar nuevos ciclos de bajas pendientes. Los jobs controlan su habilitación; cada elemento se
 * procesa mediante su handler transaccional, sin una transacción para todo el lote.
 */
public interface AvatarMaintenanceUseCase {
  /**
   * Consulta hasta el máximo indicado de intentos UNCONFIRMED cuyo confirmationDeadline ya venció
   * según el reloj de aplicación. Invoca el comando de expiración de cada intento, que bloquea al
   * propietario y vuelve a comprobar su estado antes de marcarlo EXPIRED/NO_CONFIRMATION. No
   * solicita por sí mismo borrar archivos ni renueva la URL PUT.
   *
   * @param maximumUploadAttemptsPerBatch cantidad máxima de intentos a consultar; debe ser positiva
   * @throws IllegalArgumentException si el máximo es cero o negativo
   * @throws RuntimeException si falla una consulta o comando; se interrumpe el lote y las
   *     transacciones de elementos anteriores ya confirmadas permanecen confirmadas
   */
  void expireUploadAttemptsPastConfirmationDeadline(int maximumUploadAttemptsPerBatch);

  /**
   * Consulta hasta el máximo indicado de bajas sin confirmación cuyo retryAfter ya venció. Invoca
   * el comando de reintento de cada baja: éste bloquea su registro y comprueba que llegó el plazo y
   * se publicó el mensaje anterior antes de crear otro ciclo en outbox. El comando puede posponer
   * el plazo sin generar otro evento si la publicación fue tardía. Este método no publica mensajes
   * al broker ni declara completada la eliminación en GCS.
   *
   * @param maximumDeletionRequestsPerBatch cantidad máxima de bajas a consultar; debe ser positiva
   * @throws IllegalArgumentException si el máximo es cero o negativo
   * @throws RuntimeException si falla una consulta o comando; se interrumpe el lote sin revertir
   *     transacciones de elementos anteriores ya confirmadas
   */
  void requestNextExecutionCycleForDueAvatarDeletions(int maximumDeletionRequestsPerBatch);
}
