package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.mapper.InboxEntityMapper;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.InboxEntry;
import com.discordia.bis.application.model.valueObject.InboxState;
import com.discordia.bis.application.port.out.InboxRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(
    "${bis.validation.enabled:false} || ${bis.deletion.enabled:false} || ${bis.thumbnail.enabled:false}")
public class InboxRepositoryAdapter implements InboxRepository {
  private final InboxJpaRepository inboxJpaRepository;
  private final InboxEntityMapper inboxEntityMapper;

  @Override
  public void recordMalformed(String key, String eventId, String fingerprint) {
    inboxJpaRepository.recordMalformed(key, eventId, fingerprint);
  }

  @Override
  public Optional<InboxEntry> getByKey(String key) {
    return this.inboxJpaRepository.findById(key).map(inboxEntityMapper::fromEntity);
  }

  @Override
  public void cancelEntryByKeyOrFail(String key) {
    this.inboxJpaRepository
        .findById(key)
        .orElseThrow(MessageConflict::new)
        .setState(InboxState.CANCELLED);
  }

  @Override
  public void markCompletedByKeyOrFail(String key) {
    this.inboxJpaRepository
        .findById(key)
        .orElseThrow(MessageConflict::new)
        .setState(InboxState.COMPLETED);
  }

  @Override
  public void markCompletedByKeysIfStateIsAdmitted(List<String> keys) {
    if (keys != null && !keys.isEmpty()) {
      this.inboxJpaRepository.markCompletedWithOperationKeys(keys);
    }
  }

  @Override
  public void save(InboxEntry inboxEntry) {
    this.inboxJpaRepository.save(this.inboxEntityMapper.toEntity(inboxEntry));
  }
}
