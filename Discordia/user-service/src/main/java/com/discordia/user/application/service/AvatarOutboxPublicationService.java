package com.discordia.user.application.service;

import com.discordia.user.application.model.AvatarPublication;
import com.discordia.user.application.port.out.AvatarMessagePublisher;
import com.discordia.user.application.port.out.AvatarPublicationRepository;
import java.time.Duration;
import lombok.RequiredArgsConstructor;

/** Orquesta publicación fuera de transacción y consolidación mediante el token vigente. */
@RequiredArgsConstructor
public final class AvatarOutboxPublicationService {
  private final AvatarPublicationRepository repository;
  private final AvatarMessagePublisher publisher;
  private final Duration initialBackoff;
  private final Duration maximumBackoff;

  /** Devuelve el número de fallo registrado, o cero al publicar/conservar un reclamo obsoleto. */
  public int publish(AvatarPublication publication) {
    try {
      publisher.publish(publication);
      repository.confirm(publication);
      return 0;
    } catch (RuntimeException failure) {
      return repository.fail(publication, publication.retryDelay(initialBackoff, maximumBackoff))
          ? (int) Math.min(Integer.MAX_VALUE, (long) publication.failures() + 1)
          : 0;
    }
  }
}
