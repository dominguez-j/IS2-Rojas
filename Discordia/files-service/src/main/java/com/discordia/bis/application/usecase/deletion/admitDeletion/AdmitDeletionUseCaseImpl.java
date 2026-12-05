package com.discordia.bis.application.usecase.deletion.admitDeletion;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Guarda la admisión durable de una baja antes de que el receptor confirme el mensaje. */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class AdmitDeletionUseCaseImpl implements AdmitDeletionUseCase {
  private final AdmitDeletionHandler admitDeletionHandler;

  @Override
  public DeletionAdmissionResult handle(DeletionRequest deletionRequest) {
    return admitDeletionHandler.handle(new AdmitDeletion(deletionRequest));
  }
}
