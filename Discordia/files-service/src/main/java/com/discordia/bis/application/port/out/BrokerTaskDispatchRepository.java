package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.RecoveryTaskTiming;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Trabajo con intención durable de señal, conservada en la tarea. */
public interface BrokerTaskDispatchRepository {
  /**
   * Reclama por identidad con token y reloj de PostgreSQL.
   *
   * @param flow grupo al que debe pertenecer la tarea
   * @param id identidad de tarea
   * @param owner dueño no vacío
   * @param lease duración positiva
   * @return reclamo si es elegible y pertenece al grupo, o vacío
   */
  Optional<TaskClaim> claimBrokerTask(BrokerTaskFlow flow, UUID id, String owner, Duration lease);

  /**
   * Calcula el tiempo hasta el siguiente intento o el vencimiento de una reserva.
   *
   * @param flow grupo al que debe pertenecer la tarea
   * @param id identidad de tarea
   * @return espera no negativa, o vacío para una tarea terminal, desconocida o ajena
   */
  Optional<Duration> pendingDelay(BrokerTaskFlow flow, UUID id);

  /**
   * Adquiere la próxima ventana compartida de doce horas.
   *
   * @param flow grupo que se recupera
   * @return corte UTC de PostgreSQL, o vacío si la ventana todavía no está disponible
   */
  Optional<Instant> startBrokerTaskRecovery(BrokerTaskFlow flow);

  /**
   * Lee tareas no terminales elegibles al corte y tareas READY sin confirmación.
   *
   * @param flow grupo que se recupera
   * @param cutoff corte de la ventana
   * @param after último ID leído, o vacío para comenzar
   * @return página ascendente de hasta cien tareas y sus tiempos para observabilidad
   */
  List<RecoveryTaskTiming> brokerTaskRecoveryPage(
      BrokerTaskFlow flow, Instant cutoff, Optional<UUID> after);

  /**
   * Registra un confirm positivo de LavinMQ en una transacción corta.
   *
   * @param id identidad de la tarea cuya señal fue aceptada
   */
  void confirmBrokerTaskDispatch(UUID id);
}
