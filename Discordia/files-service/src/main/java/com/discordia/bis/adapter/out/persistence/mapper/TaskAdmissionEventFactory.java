package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.scheduled.TaskAdmissionEvent;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Crea el aviso local de una tarea según su tipo y, para bajas, su familia persistida. */
public interface TaskAdmissionEventFactory {
  /**
   * Construye el aviso que puede emitir el adaptador dentro de la transacción de admisión.
   *
   * @param kind tipo no nulo de la tarea insertada
   * @param taskId identidad no nula de la tarea insertada
   * @param deletionFlow consulta de familia que se evalúa solo para una tarea DELETE
   * @return aviso de despacho o vacío si la tarea no tiene disparador poscommit
   */
  Optional<TaskAdmissionEvent> create(
      TaskKind kind, UUID taskId, Supplier<Optional<BrokerTaskFlow>> deletionFlow);
}
