package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.OutboxEntity;
import com.discordia.bis.adapter.out.persistence.mapper.OutboxEntityMapper;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.MissingOutboxEvent;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.model.valueObject.OutboxState;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public final class OutboxRepositoryAdapter implements OutboxRepository {
  private final OutboxJpaRepository outboxJpaRepository;
  private final OutboxEntityMapper outboxEntityMapper;
  private final TimeProvider timeProvider;

  @Override
  public OutboxEntry setPendingByKeyOrFailAndGet(String key) {
    var event = this.outboxJpaRepository.findByResultKey(key).orElseThrow(MessageConflict::new);
    event.reopen();
    return this.outboxEntityMapper.fromEntity(event);
  }

  @Override
  public boolean reopenSent(UUID eventId, String expectedType) {
    var event =
        outboxJpaRepository
            .lockByEventId(eventId)
            .filter(entry -> entry.getState() == OutboxState.SENT)
            .filter(entry -> expectedType.equals(entry.getEventType()));
    event.ifPresent(OutboxEntity::reopen);
    return event.isPresent();
  }

  @Override
  public Optional<OutboxEntry> findById(UUID eventId) {
    return this.outboxJpaRepository.findById(eventId).map(this.outboxEntityMapper::fromEntity);
  }

  @Override
  public void save(OutboxEntry entry) {
    this.outboxJpaRepository.saveAndFlush(this.outboxEntityMapper.toEntity(entry));
  }

  @Override
  public boolean markEntrySent(OutboxEntry entry) {
    var entity = this.outboxJpaRepository.findById(entry.eventId());
    return entity
        .map(
            value -> {
              if (OutboxState.PENDING.equals(value.getState())) {
                value.markSent(this.timeProvider.now());
              } else if (!OutboxState.SENT.equals(value.getState())) throw new MissingOutboxEvent();
              return true;
            })
        .orElse(false);
  }
}
