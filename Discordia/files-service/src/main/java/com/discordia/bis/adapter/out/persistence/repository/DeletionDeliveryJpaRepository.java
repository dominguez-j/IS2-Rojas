package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import java.util.*;
import org.springframework.data.jpa.repository.*;

/**
 * Acceso JPA a DeletionDeliveryEntity; las consultas de bloqueo se invocan en transacciones cortas.
 */
public interface DeletionDeliveryJpaRepository
    extends JpaRepository<DeletionDeliveryEntity, DeletionDeliveryIdEntity> {

  /**
   * Consulta los recibos numerados de una baja.
   *
   * @param deletionId identidad estable de baja
   * @return recibos de todos sus ciclos
   */
  List<DeletionDeliveryEntity> findByIdDeletionId(UUID deletionId);
}
