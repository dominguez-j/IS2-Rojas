package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.shared.TransactionUtilities;
import jakarta.persistence.EntityManager;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Operaciones comunes del adaptador: transacciones cortas, reloj de base y JSON de coordinación.
 */
@Getter
@RequiredArgsConstructor
public final class PersistenceStore {
  private final EntityManager entityManager;
  private final UploadControlJpaRepository uploads;
  private final PromotionJpaRepository promotions;
  private final DeletionRequestJpaRepository deletions;
  private final DeletionDeliveryJpaRepository deliveries;
  private final InboxJpaRepository inbox;
  private final OutboxJpaRepository outbox;
  private final WorkerTaskJpaRepository tasks;
  private final TransactionTemplate transaction;
  private final JsonMapper json;

  public <T> T transact(Supplier<T> work) {
    return new TransactionUtilities(transaction).transact(work);
  }
}
