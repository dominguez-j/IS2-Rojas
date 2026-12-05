package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.mapper.DeletionDeliveryEntityMapper;
import com.discordia.bis.adapter.out.persistence.mapper.DeletionDeliveryIdEntityMapper;
import com.discordia.bis.application.model.valueObject.DeletionDelivery;
import com.discordia.bis.application.model.valueObject.DeletionDeliveryId;
import com.discordia.bis.application.port.out.DeletionDeliveryRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class DeletionDeliveryRepositoryAdapter implements DeletionDeliveryRepository {
  private final DeletionDeliveryJpaRepository deletionDeliveryJpaRepository;
  private final DeletionDeliveryEntityMapper deletionDeliveryEntityMapper;
  private final DeletionDeliveryIdEntityMapper deletionDeliveryIdEntityMapper;

  @Override
  public boolean existsById(DeletionDeliveryId deletionDeliveryId) {
    return this.deletionDeliveryJpaRepository.existsById(
        this.deletionDeliveryIdEntityMapper.toEntity(deletionDeliveryId));
  }

  @Override
  public List<DeletionDelivery> listByDeletionId(UUID deletionId) {
    return this.deletionDeliveryJpaRepository.findByIdDeletionId(deletionId).stream()
        .map(this.deletionDeliveryEntityMapper::fromEntity)
        .toList();
  }

  @Override
  public void save(DeletionDelivery delivery) {
    this.deletionDeliveryJpaRepository.saveAndFlush(
        this.deletionDeliveryEntityMapper.toEntity(delivery));
  }
}
