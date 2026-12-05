package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Acceso JPA a OutboxEntity; las consultas de bloqueo se invocan en transacciones cortas. */
public interface OutboxJpaRepository extends JpaRepository<OutboxEntity, UUID> {

  /**
   * Encuentra el resultado durable único de una operación.
   *
   * @param resultKey identidad lógica de resultado
   * @return evento asociado, o vacío
   */
  Optional<OutboxEntity> findByResultKey(String resultKey);

  /**
   * @param eventId identidad durable de publicación
   * @return evento bloqueado hasta el cierre de la transacción, o vacío
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select entry from OutboxEntity entry where entry.eventId = :eventId")
  Optional<OutboxEntity> lockByEventId(@Param("eventId") UUID eventId);
}
