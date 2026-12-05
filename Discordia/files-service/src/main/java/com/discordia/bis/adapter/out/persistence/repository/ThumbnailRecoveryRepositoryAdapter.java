package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;
import com.discordia.bis.application.port.out.ThumbnailRecoveryRepository;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
public final class ThumbnailRecoveryRepositoryAdapter implements ThumbnailRecoveryRepository {
  private final ThumbnailRecoveryJpaRepository rows;

  @Override
  public List<ThumbnailAdmission> findCandidates(Optional<UUID> after, int limit) {
    return rows.findCandidates(after.orElse(null), null, limit).stream().map(this::map).toList();
  }

  @Override
  public Optional<ThumbnailAdmission> findCandidate(UUID uploadId) {
    return rows.findCandidates(null, uploadId, 1).stream().map(this::map).findFirst();
  }

  private ThumbnailAdmission map(Object[] row) {
    return new ThumbnailAdmission(
        (UUID) row[0],
        new ObjectVersion((String) row[1], (String) row[2], ((Number) row[3]).longValue()),
        new ObjectVersion((String) row[4], (String) row[5], ((Number) row[6]).longValue()),
        false);
  }
}
