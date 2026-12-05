package com.discordia.bis.application.query.deletion.findObjectLocationFamily;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.factory.objectLocation.ObjectLocationFactory;
import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.PromotionRepository;
import com.discordia.bis.application.port.out.UploadControlRepository;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class FindObjectLocationFamilyImpl implements FindObjectLocationFamily {
  private final UploadControlRepository uploadControlRepository;
  private final PromotionRepository promotionRepository;
  private final ObjectLocationFactory objectLocationFactory;
  private final PayloadService payloadService;
  private final ConfigVault configVault;

  @Override
  public String execute(UUID uploadId, UploadKind kind) {
    var locations = new LinkedHashSet<ObjectLocation>();
    locations.add(new ObjectLocation(configVault.pendingBucket(), kind.pendingObject(uploadId)));
    locations.add(
        new ObjectLocation(configVault.validatedBucket(), kind.validatedObject(uploadId)));
    if (kind.hasThumbnail())
      locations.add(
          new ObjectLocation(
              configVault.validatedBucket(), ThumbnailJob.destinationObject(uploadId)));
    var sources = this.getSourceLocationsForUploadId(uploadId);
    if (sources.stream().anyMatch(source -> !source.object().equals(kind.pendingObject(uploadId))))
      throw new MessageConflict();
    locations.addAll(sources);
    locations.addAll(this.getDestinationLocationsForUploadId(uploadId));
    return this.payloadService.buildPayloadFromLocations(locations);
  }

  private Set<ObjectLocation> getSourceLocationsForUploadId(UUID uploadId) {
    var locations = new LinkedHashSet<ObjectLocation>();
    this.uploadControlRepository
        .getById(uploadId)
        .flatMap(objectLocationFactory::fromUploadControl)
        .ifPresent(locations::add);
    return locations;
  }

  private Set<ObjectLocation> getDestinationLocationsForUploadId(UUID uploadId) {
    var locations = new LinkedHashSet<ObjectLocation>();
    this.promotionRepository
        .findByUploadId(uploadId)
        .forEach(promotion -> locations.add(objectLocationFactory.fromPromotion(promotion)));
    return locations;
  }
}
