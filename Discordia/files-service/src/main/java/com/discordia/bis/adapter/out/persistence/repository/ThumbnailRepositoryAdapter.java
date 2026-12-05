package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.ThumbnailRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Serializa el snapshot inmutable; invariantes y coordinación se resuelven en aplicación. */
@Component
@RequiredArgsConstructor
@ConditionalOnExpression("${bis.validation.enabled:false} || ${bis.thumbnail.enabled:false}")
public final class ThumbnailRepositoryAdapter implements ThumbnailRepository {
  private final ThumbnailGenerationJpaRepository rows;
  private final JsonMapper json;

  @Override
  public Optional<ThumbnailJob> find(UUID uploadId) {
    return rows.findById(uploadId)
        .map(
            entity -> {
              return json.readValue(entity.getPayload(), ThumbnailJob.class);
            });
  }

  @Override
  public boolean insertIfAbsent(ThumbnailJob job) {
    return rows.insertIfAbsent(job.uploadId(), json.writeValueAsString(job)) == 1;
  }

  @Override
  public void save(ThumbnailJob job) {
    var entity = rows.findById(job.uploadId()).orElseThrow(MessageConflict::new);
    entity.setPayload(json.writeValueAsString(job));
    rows.saveAndFlush(entity);
  }
}
