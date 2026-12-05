package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.application.model.AvatarPublication;
import com.discordia.user.application.port.out.AvatarPublicationRepository;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.support.TransactionTemplate;

/** Adaptador de coordinación, con transacciones cortas independientes de la llamada al broker. */
@RequiredArgsConstructor
public final class AvatarPublicationRepositoryAdapter implements AvatarPublicationRepository {
  private final AvatarOutboxRepository repository;
  private final TransactionTemplate transaction;

  @Override
  public List<AvatarPublication> claim(int capacity, Duration lease) {
    if (capacity < 1 || lease == null || lease.toMillis() < 1)
      throw new IllegalArgumentException("Invalid publication claim");
    return transaction.execute(
        status ->
            repository.claim(capacity, UUID.randomUUID(), lease.toMillis()).stream()
                .map(
                    row ->
                        new AvatarPublication(
                            row.getEventId(),
                            row.getLeaseToken(),
                            row.getEventType(),
                            row.getExchangeName(),
                            row.getRoutingKey(),
                            row.getPayload(),
                            row.getAttempts()))
                .toList());
  }

  @Override
  public boolean confirm(AvatarPublication publication) {
    return Boolean.TRUE.equals(
        transaction.execute(
            status -> repository.confirm(publication.eventId(), publication.token()) == 1));
  }

  @Override
  public boolean fail(AvatarPublication publication, Duration delay) {
    return Boolean.TRUE.equals(
        transaction.execute(
            status ->
                repository.fail(publication.eventId(), publication.token(), delay.toMillis())
                    == 1));
  }
}
