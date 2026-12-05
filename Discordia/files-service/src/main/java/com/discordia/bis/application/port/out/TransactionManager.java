package com.discordia.bis.application.port.out;

import java.util.function.Supplier;

/**
 * Unidad atómica de persistencia durable. La implementación debe compartir una transacción entre
 * los repositorios participantes; no incluye GCS ni broker y no exige una API SQL.
 */
public interface TransactionManager {
  /**
   * Ejecuta el trabajo y confirma antes de devolver si abrió la transacción. Si ya hay una activa,
   * participa en ella: la confirmación queda a cargo del llamador exterior. Un fallo revierte las
   * escrituras participantes; un error de comunicación durante commit puede dejar su desenlace
   * incierto. No reintenta ni ejecuta efectos externos.
   *
   * @param work operación no nula sobre repositorios de la misma unidad durable
   * @param <T> tipo del resultado
   * @return resultado confirmado
   * @throws com.discordia.bis.application.exception.MessageConflict ante identidad duplicada
   *     incompatible
   * @throws com.discordia.bis.application.exception.PersistenceFailure ante fallo técnico, incluido
   *     commit incierto
   */
  <T> T transact(Supplier<T> work);

  /**
   * Ejecuta una unidad atómica sin resultado. Conserva las mismas garantías y errores de transact.
   *
   * @param work operación no nula, sin GCS ni broker
   */
  void mutate(Runnable work);
}
