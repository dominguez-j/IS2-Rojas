package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.WorkerDispatchRecoveryEntity;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Ventanas durables del respaldo compartidas entre réplicas. */
public interface WorkerDispatchRecoveryJpaRepository
    extends JpaRepository<WorkerDispatchRecoveryEntity, String> {
  /**
   * Reclama el inicio de una ventana, como máximo cada doce horas con reloj PostgreSQL.
   *
   * @param kind grupo registrado en la tabla
   * @return corte de la ventana o vacío si todavía no se puede reclamar
   */
  @Query(
      value =
          """
      UPDATE worker_dispatch_recovery
      SET next_scan_at = statement_timestamp() + interval '12 hours'
      WHERE kind = :kind AND next_scan_at <= statement_timestamp()
      RETURNING statement_timestamp()
      """,
      nativeQuery = true)
  Optional<Instant> start(@Param("kind") String kind);
}
