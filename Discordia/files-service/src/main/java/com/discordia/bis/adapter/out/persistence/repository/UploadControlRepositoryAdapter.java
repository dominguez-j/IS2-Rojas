package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.mapper.UploadControlMapper;
import com.discordia.bis.adapter.shared.ObjectUtilities;
import com.discordia.bis.application.model.valueObject.UploadControl;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.UploadControlRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(
    "${bis.validation.enabled:false} || ${bis.deletion.enabled:false} || ${bis.thumbnail.enabled:false}")
public class UploadControlRepositoryAdapter implements UploadControlRepository {
  private final UploadControlJpaRepository uploadControlJpaRepository;
  private final UploadControlMapper uploadControlMapper;
  private final TimeProvider timeProvider;
  private final ObjectUtilities objects;

  @Override
  public Optional<UploadControl> getById(UUID uploadId) {
    return this.uploadControlJpaRepository
        .findById(uploadId)
        .map(this.uploadControlMapper::fromEntity);
  }

  @Override
  public void insertIfAbsent(UploadControl uploadControl, boolean cancelled) {
    this.uploadControlJpaRepository.insertIfAbsent(
        uploadControl.uploadId(),
        uploadControl.sourceBucket(),
        uploadControl.sourceObject(),
        uploadControl.sourceGeneration(),
        cancelled);
  }

  @Override
  public void markDeleteRequested(UploadControl uploadControl) {
    var control = this.uploadControlJpaRepository.findById(uploadControl.uploadId());
    control.ifPresent(value -> value.setDeletionRequestedAt(this.timeProvider.now()));
    control.ifPresent(this.uploadControlJpaRepository::save);
  }

  @Override
  public Optional<UploadControl> lockById(UUID uploadId) {
    return this.uploadControlJpaRepository
        .lock(uploadId)
        .map(
            entity -> {
              objects.refresh(entity);
              return uploadControlMapper.fromEntity(entity);
            });
  }
}
