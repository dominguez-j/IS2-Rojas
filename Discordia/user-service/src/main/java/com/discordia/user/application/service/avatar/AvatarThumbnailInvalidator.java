package com.discordia.user.application.service.avatar;

import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Invalida miniaturas dentro de la transacción del caso de uso que las vuelve inaccesibles. */
@Component
@RequiredArgsConstructor
public final class AvatarThumbnailInvalidator {
  private final AvatarThumbnailRepositoryPort thumbnails;

  public void invalidate(UUID uploadId, Instant at) {
    thumbnails
        .findById(uploadId)
        .filter(thumbnail -> thumbnail.isServable())
        .ifPresent(thumbnail -> thumbnails.save(thumbnail.invalidate(at)));
  }

  public void invalidateAll(Collection<UUID> uploadIds, Instant at) {
    uploadIds.forEach(uploadId -> invalidate(uploadId, at));
  }

  /** Invalida todas las miniaturas registradas para las cargas del propietario. */
  public void invalidateAllForOwner(Username owner, Instant at) {
    invalidateAll(thumbnails.findUploadIdsByOwner(owner), at);
  }
}
