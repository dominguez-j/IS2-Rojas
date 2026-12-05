package com.discordia.bis.application.usecase.deletion.admitDeletion;

import com.discordia.bis.application.command.deletion.recordDeletionDelivery.RecordDeletionDelivery;
import com.discordia.bis.application.command.deletion.recordDeletionDelivery.RecordDeletionDeliveryHandler;
import com.discordia.bis.application.command.deletion.updateDeletionRequestNo.CancelPastDeletionRequest;
import com.discordia.bis.application.command.deletion.updateDeletionRequestNo.CancelPastDeletionRequestHandler;
import com.discordia.bis.application.command.upload.lockUploadForDeletionRequest.LockUploadForDeletionRequestHandler;
import com.discordia.bis.application.model.factory.deletionObligation.DeletionObligationFactory;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.deletion.findObjectLocationFamily.FindObjectLocationFamily;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import com.discordia.bis.application.usecase.deletion.replayOrEnqueueDeletion.ReplayOrEnqueueDeletion;
import com.discordia.bis.application.usecase.deletion.replayOrEnqueueDeletion.ReplayOrEnqueueDeletionUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class AdmitDeletionHandlerImpl implements AdmitDeletionHandler {
  private final DeletionObligationRepository deletionObligationRepository;
  private final DeletionObligationFactory deletionObligationFactory;
  private final TransactionManager transactionManager;

  private final LockUploadForDeletionRequestHandler lockUploadDeletionRequestHandler;
  private final FindObjectLocationFamily findObjectLocationFamily;
  private final CancelPastDeletionRequestHandler cancelPastDeletionRequestHandler;
  private final RecordDeletionDeliveryHandler recordDeletionDeliveryHandler;
  private final ReplayOrEnqueueDeletionUseCase replayOrEnqueueDeletionHandler;

  public DeletionAdmissionResult handle(AdmitDeletion command) {
    var request = command.request();
    return new DeletionAdmissionResult(
        this.transactionManager.transact(() -> admitLocked(request)));
  }

  private boolean admitLocked(DeletionRequest request) {
    this.lockUploadDeletionRequestHandler.handle(request);

    var existing = deletionObligationRepository.getLocked(request);
    var obligation =
        existing.orElseGet(
            () ->
                deletionObligationRepository.saveAndGet(
                    request,
                    this.findObjectLocationFamily.execute(request.uploadId(), request.kind())));
    if (!this.recordDeletionDeliveryHandler
        .handle(new RecordDeletionDelivery(request, obligation))
        .recorded()) return false;
    long previous = existing.map(DeletionObligation::latestRequestNo).orElse(0L);
    if (this.cancelPastDeletionRequestHandler
        .handle(new CancelPastDeletionRequest(request, previous))
        .cancelled()) {
      return false;
    }
    obligation =
        this.deletionObligationFactory.fromObligationWithRequestNo(obligation, request.requestNo());
    if (this.replayOrEnqueueDeletionHandler
        .handle(new ReplayOrEnqueueDeletion(obligation, request, previous))
        .enqueued()) {
      obligation =
          this.deletionObligationFactory.fromObligationWithState(
              obligation, DeletionRequestState.ACTIVE);
    }
    this.deletionObligationRepository.save(obligation);
    return true;
  }
}
