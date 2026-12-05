package com.discordia.bis.application.port.in;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import java.util.UUID;

/** Operaciones del flujo de limpieza y baja de adjuntos. */
public interface AttachmentCleanupApplicationService {
  /**
   * Ejecuta el trabajo elegible o confirma su señal diferida.
   *
   * @param uploadId identidad de la carga
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  void execute(UUID uploadId);

  /**
   * Aplica la decisión de cierre vigente.
   *
   * @param uploadId identidad de la carga
   * @param result decisión de Messaging
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  void acceptClosure(UUID uploadId, AttachmentClosureResult result);

  /**
   * Admite una baja o reenvía su desenlace estable.
   *
   * @param command solicitud no nula de Messaging
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  void admitDeletion(LinkedAttachmentDeletion command);

  /**
   * Intenta publicar la señal de una carga admitida.
   *
   * @param uploadId identidad de la carga
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  void dispatch(UUID uploadId);

  /**
   * Ejecuta el barrido de señales si gana la ventana.
   *
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  void recover();

  /**
   * Programa un callback para el respaldo.
   *
   * @param trigger callback breve que delega a capacidad local
   * @return registro cancelable propiedad del invocador
   * @throws RuntimeException si falla la persistencia o una integración requerida
   */
  PeriodicScheduler.Registration startRecovery(Runnable trigger);
}
