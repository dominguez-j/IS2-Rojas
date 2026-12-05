package com.discordia.bis.application.model.factory.deletionDelivery;

import com.discordia.bis.application.model.valueObject.DeletionDelivery;
import com.discordia.bis.application.model.valueObject.DeletionDeliveryId;
import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.policy.MessageIdentityPolicy;
import org.springframework.stereotype.Component;

@Component
public class DeletionDeliveryFactoryImpl implements DeletionDeliveryFactory {
  @Override
  public DeletionDelivery fromDeletionRequest(
      DeletionRequest request, DeletionObligation obligation) {
    var fingerprint = MessageIdentityPolicy.fingerprint(request.identity());
    var id = new DeletionDeliveryId(request.deletionId(), request.requestNo());
    return DeletionDelivery.builder()
        .id(id)
        .eventId(request.eventId())
        .payloadHash(fingerprint)
        .obligation(obligation)
        .build();
  }
}
