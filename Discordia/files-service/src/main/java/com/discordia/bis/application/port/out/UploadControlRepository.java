package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.UploadControl;
import java.util.Optional;
import java.util.UUID;

/**
 * Coordinación durable de una carga. Las mutaciones participan en la transacción del caso de uso.
 */
public interface UploadControlRepository {
  /**
   * Consulta sin adquirir exclusión.
   *
   * @param uploadId identificador no nulo de la carga
   * @return control existente o vacío si todavía no se conoce
   */
  Optional<UploadControl> getById(UUID uploadId);

  /**
   * Inserta sin reemplazar un control existente ni levantar una cancelación previa.
   *
   * @param uploadControl identidad y origen conocidos; origen ausente para bajas anticipadas
   * @param cancelled indica si la carga nace cancelada
   */
  void insertIfAbsent(UploadControl uploadControl, boolean cancelled);

  /**
   * Registra la cancelación con reloj de persistencia; requiere el lock de la carga.
   *
   * @param uploadControl control existente que se desea cancelar
   */
  void markDeleteRequested(UploadControl uploadControl);

  /**
   * Serializa cambios de una carga hasta finalizar la transacción activa del llamador.
   *
   * @param uploadId identificador no nulo de la carga
   * @return control bloqueado o vacío si no existe; no conserva locks después del commit
   */
  Optional<UploadControl> lockById(UUID uploadId);
}
