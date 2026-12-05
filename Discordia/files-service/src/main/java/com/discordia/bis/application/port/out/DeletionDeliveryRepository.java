package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.DeletionDelivery;
import com.discordia.bis.application.model.valueObject.DeletionDeliveryId;
import java.util.List;
import java.util.UUID;

/** Recibos por (deletion_id, request_no); sus escrituras comparten la transacción de admisión. */
public interface DeletionDeliveryRepository {
  /**
   * Comprueba la identidad del intento recibido, sin bloquearlo ni insertarlo.
   *
   * @param deletionDeliveryId identidad compuesta no nula
   * @return true si ese número de solicitud ya fue admitido
   */
  boolean existsById(DeletionDeliveryId deletionDeliveryId);

  /**
   * Consulta los recibos de una obligación, sin crear tareas.
   *
   * @param deletionId identificador no nulo de la obligación
   * @return recibos existentes, o lista vacía
   */
  List<DeletionDelivery> listByDeletionId(UUID deletionId);

  /**
   * Inserta o actualiza el recibo indicado; no cambia por sí sola la obligación ni el inbox.
   *
   * @param delivery representación completa con identidad compuesta y obligación asociada
   */
  void save(DeletionDelivery delivery);
}
