package com.discordia.bis.application.model.factory.deletionObligation;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequestState;
import org.springframework.stereotype.Component;

@Component
public class DeletionObligationFactoryImpl implements DeletionObligationFactory {
  @Override
  public DeletionObligation fromObligationWithRequestNo(
      DeletionObligation request, long requestNo) {
    return new DeletionObligation(
        request.deletionId(),
        request.uploadId(),
        requestNo,
        request.reason(),
        request.state(),
        request.notBefore(),
        request.locations(),
        request.kind());
  }

  @Override
  public DeletionObligation fromObligationWithState(
      DeletionObligation request, DeletionRequestState state) {
    return new DeletionObligation(
        request.deletionId(),
        request.uploadId(),
        request.latestRequestNo(),
        request.reason(),
        state,
        request.notBefore(),
        request.locations(),
        request.kind());
  }
}
