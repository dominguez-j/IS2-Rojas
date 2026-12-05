package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarOutboxEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Sentencias PostgreSQL pequeñas; los locks solo duran la transacción de cada operación. */
public interface AvatarOutboxRepository extends JpaRepository<AvatarOutboxEntity, UUID> {
  /**
   * Lee mensajes nuevos y originales legacy de una obligación, sin modificar sus payloads.
   *
   * @param deletionId obligación
   * @return payloads conservados para comprobar números de ejecución conocidos
   */
  @Query(
      value =
          """
      SELECT payload FROM avatar_outbox WHERE deletion_id=:deletionId
      UNION ALL
      SELECT source.payload FROM outbox_events source
      JOIN avatar_outbox_legacy_source link ON link.source_event_id=source.event_id
      JOIN avatar_outbox current_event ON current_event.event_id=link.event_id
      WHERE current_event.deletion_id=:deletionId
      """,
      nativeQuery = true)
  List<String> requestPayloads(@Param("deletionId") UUID deletionId);

  /**
   * Reclama filas elegibles sin esperar locks de otras instancias.
   *
   * @param capacity máximo del lote
   * @param token identidad nueva del reclamo
   * @param leaseMillis duración positiva de la reserva
   * @return filas reservadas; ninguna llamada al broker ocurre aquí
   */
  @Query(
      value =
          """
      WITH due AS (
        SELECT event_id FROM avatar_outbox
        WHERE published_at IS NULL AND next_attempt_at <= statement_timestamp()
          AND (lease_until IS NULL OR lease_until <= statement_timestamp())
        ORDER BY next_attempt_at, event_id LIMIT :capacity FOR UPDATE SKIP LOCKED
      )
      UPDATE avatar_outbox e SET lease_token=:token,
        lease_until=statement_timestamp()+:leaseMillis * INTERVAL '1 millisecond'
      FROM due WHERE e.event_id=due.event_id RETURNING e.*
      """,
      nativeQuery = true)
  List<AvatarOutboxEntity> claim(
      @Param("capacity") int capacity,
      @Param("token") UUID token,
      @Param("leaseMillis") long leaseMillis);

  /**
   * Confirma una reserva no vencida y libera sus campos.
   *
   * @param id evento
   * @param token reclamo vigente
   * @return cantidad de filas actualizadas: cero para un reclamo obsoleto
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE avatar_outbox SET published_at=statement_timestamp(), lease_token=NULL, lease_until=NULL
      WHERE event_id=:id AND lease_token=:token AND lease_until > statement_timestamp()
        AND published_at IS NULL
      """,
      nativeQuery = true)
  int confirm(@Param("id") UUID id, @Param("token") UUID token);

  /**
   * Registra un fallo sin abandonar la publicación ni cambiar el mensaje.
   *
   * @param id evento
   * @param token reclamo vigente
   * @param delayMillis espera acotada
   * @return cantidad de filas actualizadas: cero para un reclamo obsoleto
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE avatar_outbox SET attempts=CASE WHEN attempts < 2147483647 THEN attempts+1 ELSE attempts END,
        next_attempt_at=statement_timestamp()+:delayMillis * INTERVAL '1 millisecond',
        lease_token=NULL, lease_until=NULL
      WHERE event_id=:id AND lease_token=:token AND lease_until > statement_timestamp()
        AND published_at IS NULL
      """,
      nativeQuery = true)
  int fail(
      @Param("id") UUID id, @Param("token") UUID token, @Param("delayMillis") long delayMillis);
}
