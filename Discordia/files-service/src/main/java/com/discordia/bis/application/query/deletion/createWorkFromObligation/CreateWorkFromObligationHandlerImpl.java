package com.discordia.bis.application.query.deletion.createWorkFromObligation;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionWork;
import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.PromotionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class CreateWorkFromObligationHandlerImpl implements CreateWorkFromObligationHandler {
  private final PromotionRepository promotionRepository;
  private final PayloadService payloadService;

  @Override
  public DeletionWork handle(DeletionObligation deletionObligation) {
    var locations = this.payloadService.getLocationFromPayload(deletionObligation.locations());
    this.promotionRepository
        .findByUploadId(deletionObligation.uploadId())
        .forEach(
            promotion ->
                locations.add(
                    new ObjectLocation(
                        promotion.destinationBucket(), promotion.destinationObject())));
    return new DeletionWork(
        deletionObligation.deletionId(),
        deletionObligation.uploadId(),
        deletionObligation.kind(),
        locations);
  }
}
