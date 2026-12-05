package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AttachmentCleanupRecoveryEntity;
import org.springframework.data.jpa.repository.*;

/** Reserva de ventanas de recuperación de adjuntos entre réplicas. */
public interface AttachmentCleanupRecoveryJpaRepository
    extends JpaRepository<AttachmentCleanupRecoveryEntity, Boolean> {
  /**
   * Adquiere la ventana si ya venció la anterior. Devuelve uno si la reservó o cero si no estaba
   * disponible.
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_recovery
      SET next_scan_at = statement_timestamp() + interval '12 hours'
      WHERE id AND next_scan_at <= statement_timestamp()
      """,
      nativeQuery = true)
  int startRecovery();
}
