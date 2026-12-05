package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.mapper.PromotionMapper;
import com.discordia.bis.adapter.shared.ObjectUtilities;
import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.application.model.valueObject.PromotionState;
import com.discordia.bis.application.port.out.PromotionRepository;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(
    "${bis.validation.enabled:false} || ${bis.deletion.enabled:false} || ${bis.thumbnail.enabled:false}")
public class PromotionRepositoryAdapter implements PromotionRepository {
  private final PromotionJpaRepository promotionJpaRepository;
  private final PromotionMapper promotionMapper;
  private final ObjectUtilities objects;

  @Override
  public java.util.Optional<UUID> findUploadId(UUID promotionId) {
    return promotionJpaRepository.uploadId(promotionId);
  }

  @Override
  public java.util.Optional<Promotion> getById(UUID promotionId) {
    return promotionJpaRepository
        .findById(promotionId)
        .map(
            entity -> {
              objects.refresh(entity);
              return promotionMapper.fromEntity(entity);
            });
  }

  @Override
  public void save(Promotion promotion) {
    var existing = promotionJpaRepository.findById(promotion.promotionId());
    if (existing.isEmpty()) {
      promotionJpaRepository.saveAndFlush(promotionMapper.toEntity(promotion));
      return;
    }

    var entity = existing.orElseThrow();
    entity.setState(promotion.state());
    entity.setDestinationGeneration(promotion.destinationGeneration());
    promotionJpaRepository.flush();
  }

  @Override
  public boolean hasRecordedCopy(UUID uploadId, ObjectVersion destination) {
    return promotionJpaRepository
        .existsByUploadIdAndDestinationBucketAndDestinationObjectAndDestinationGenerationAndState(
            uploadId,
            destination.bucket(),
            destination.object(),
            destination.generation(),
            PromotionState.COPIED);
  }

  @Override
  public List<Promotion> findByUploadId(UUID uploadId) {
    return this.promotionJpaRepository.findByUploadId(uploadId).stream()
        .map(this.promotionMapper::fromEntity)
        .toList();
  }

  @Override
  public void cleanPromotionsWithId(UUID uploadId) {
    this.promotionJpaRepository.findByUploadId(uploadId).stream()
        .filter(p -> Set.of(PromotionState.UNCERTAIN, PromotionState.COPIED).contains(p.getState()))
        .forEach(p -> p.setState(PromotionState.CLEANED));
  }
}
