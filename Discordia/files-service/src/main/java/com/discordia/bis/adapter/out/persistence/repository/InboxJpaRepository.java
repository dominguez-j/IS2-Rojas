package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Acceso JPA a InboxEntity; las consultas de bloqueo se invocan en transacciones cortas. */
public interface InboxJpaRepository extends JpaRepository<InboxEntity, String> {
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
        UPDATE inbox
        SET state = 'COMPLETED'
        WHERE state = 'ADMITTED'
        AND operation_key IN :keys
    """,
      nativeQuery = true)
  void markCompletedWithOperationKeys(@Param("keys") List<String> keys);

  /**
   * Registra una entrada malformada de forma idempotente sin leer ni guardar su cuerpo.
   *
   * @param key clave del recibo
   * @param eventId ID de la entrega
   * @param hash huella del mensaje
   * @return uno si insertó, cero si ya existía
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO inbox(operation_key,event_id,payload_hash,state,technical_failures)
      VALUES (:key,:event,:hash,'FAILED',5) ON CONFLICT (operation_key) DO NOTHING
      """,
      nativeQuery = true)
  int recordMalformed(
      @Param("key") String key, @Param("event") String eventId, @Param("hash") String hash);
}
