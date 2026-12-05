package com.discordia.bis.application.query.thumbnail.findMissingThumbnails;

import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;
import com.discordia.bis.application.port.out.ThumbnailRecoveryRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
public final class FindMissingThumbnailsHandlerImpl implements FindMissingThumbnailsHandler {
  private final ThumbnailRecoveryRepository repository;

  @Override
  public List<ThumbnailAdmission> handle(Optional<UUID> after, int limit) {
    return repository.findCandidates(after, limit);
  }
}
