package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.List;
import java.util.UUID;

/** Intentos de copia registrados antes de llamar a GCS; su existencia no acredita una copia. */
public interface PromotionRepository {
  /**
   * @param promotionId promoción registrada
   * @return identidad de carga sin cargar la entidad antes de bloquear su control
   */
  java.util.Optional<UUID> findUploadId(UUID promotionId);

  /**
   * @param promotionId promoción cuyo control ya está bloqueado en la transacción activa
   * @return representación actualizada, o vacío si no existe
   */
  java.util.Optional<Promotion> getById(UUID promotionId);

  /**
   * Inserta el intento o actualiza su estado y generación de destino en la transacción activa.
   * Requiere que el llamador haya bloqueado el control de la carga.
   *
   * @param promotion estado decidido por aplicación, con identidad y destino estables
   */
  void save(Promotion promotion);

  /**
   * @param uploadId identidad del intento
   * @param destination versión exacta propuesta
   * @return si existe una promoción COPIED coincidente, sin modificar registros
   */
  boolean hasRecordedCopy(UUID uploadId, ObjectVersion destination);

  /**
   * Consulta los intentos de copia de una carga, sin acceder a GCS.
   *
   * @param uploadId identificador no nulo de la carga
   * @return intentos existentes, o lista vacía
   */
  List<Promotion> findByUploadId(UUID uploadId);

  /**
   * Marca CLEANED las promociones UNCERTAIN/COPIED tras la limpieza GCS; no borra sus registros.
   *
   * @param uploadId carga bloqueada cuya limpieza ya terminó; requiere transacción activa
   */
  void cleanPromotionsWithId(UUID uploadId);
}
