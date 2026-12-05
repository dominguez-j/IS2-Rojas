package com.discordia.bis.application.usecase.thumbnail.pollMissingThumbnails;

import com.discordia.bis.application.result.PollingRegistrationResult;
import java.time.Duration;

/** Programa admisión y reclamo del barrido durable; no ejecuta generaciones de TN. */
public interface PollMissingThumbnailsUseCase {
  /**
   * @param period demora positiva entre comprobaciones de trabajo recuperable
   * @return registro cancelable; el dueño debe cerrarlo al apagar
   */
  PollingRegistrationResult handle(Duration period);
}
