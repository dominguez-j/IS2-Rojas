package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.DeletionRequestEntity;
import com.discordia.bis.adapter.out.persistence.mapper.DeletionRequestEntityMapper;
import com.discordia.bis.adapter.shared.ObjectUtilities;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.DeletionRequestState;
import com.discordia.bis.application.model.valueObject.DeletionResult;
import com.discordia.bis.application.port.out.DeletionObligationRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class DeletionObligationRepositoryAdapter implements DeletionObligationRepository {
  private final DeletionRequestJpaRepository deletionRequestJpaRepository;
  private final WorkerDispatchRecoveryJpaRepository recoveryWindows;
  private final DeletionRequestEntityMapper deletionRequestEntityMapper;
  private final TimeProvider timeProvider;
  private final ObjectUtilities objectUtilities;

  @Override
  public Optional<DeletionObligation> getLocked(DeletionRequest request) {
    var existingRequest = deletionRequestJpaRepository.lockById(request.deletionId());
    existingRequest.ifPresent(entity -> requireSameObligation(entity, request));
    return existingRequest.map(deletionRequestEntityMapper::fromEntityToObligation);
  }

  @Override
  public Optional<DeletionObligation> getById(UUID deletionId) {
    return this.deletionRequestJpaRepository
        .findById(deletionId)
        .map(
            entity -> {
              this.objectUtilities.refresh(entity);
              return this.deletionRequestEntityMapper.fromEntityToObligation(entity);
            });
  }

  @Override
  public List<DeletionObligation> lockRecoverable(
      Optional<UUID> uploadId, Optional<Instant> cutoff, int limit) {
    return this.deletionRequestJpaRepository
        .lockRecoverable(uploadId.orElse(null), cutoff.orElse(null), limit)
        .stream()
        .map(this.deletionRequestEntityMapper::fromEntityToObligation)
        .toList();
  }

  @Override
  public Optional<Instant> startMissingReconciliationRecovery() {
    return recoveryWindows.start("MISSING_RECONCILIATION");
  }

  @Override
  public Optional<DeletionResult> markCompletedAndGet(UUID deletionId) {
    var entity = this.deletionRequestJpaRepository.findById(deletionId);
    entity.ifPresent(value -> value.complete(this.timeProvider.now()));
    entity.ifPresent(this.deletionRequestJpaRepository::save);
    return entity.map(this.deletionRequestEntityMapper::fromEntityToResult);
  }

  @Override
  public void exhaustObligationByIdOrFail(UUID deletionId) {
    var obligation =
        this.deletionRequestJpaRepository.findById(deletionId).orElseThrow(MessageConflict::new);
    this.objectUtilities.refresh(obligation);
    if (DeletionRequestState.ACTIVE.equals(obligation.getState())) {
      obligation.setState(DeletionRequestState.EXHAUSTED);
      this.deletionRequestJpaRepository.save(obligation);
    }
  }

  @Override
  public DeletionObligation saveAndGet(DeletionRequest request, String familyLocations) {
    var entity = this.deletionRequestEntityMapper.toEntityWithLocations(request, familyLocations);
    entity.setState(DeletionRequestState.ACTIVE);
    return this.deletionRequestEntityMapper.fromEntityToObligation(
        deletionRequestJpaRepository.saveAndFlush(entity));
  }

  @Override
  public void save(DeletionObligation request) {
    var entity =
        deletionRequestJpaRepository
            .findById(request.deletionId())
            .orElseThrow(MessageConflict::new);

    entity.setLatestRequestNo(request.latestRequestNo());
    entity.setState(request.state());

    deletionRequestJpaRepository.save(entity);
  }

  /**
   * Valida que la petición de baja coincida con la que ya estaba almacenada. Si no, lanza
   * MessageConflict.
   */
  private void requireSameObligation(DeletionRequestEntity previous, DeletionRequest request) {
    if (!previous.getUploadId().equals(request.uploadId())
        || previous.getKind() != request.kind()
        || !previous.getNotBefore().equals(request.notBefore())
        || !Objects.equals(previous.getReason(), request.reason())) throw new MessageConflict();
  }
}
