package com.discordia.bis.application.model.factory.objectLocation;

import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.application.model.valueObject.UploadControl;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ObjectLocationFactoryImpl implements ObjectLocationFactory {
  @Override
  public Optional<ObjectLocation> fromUploadControl(UploadControl uploadControl) {
    return uploadControl.sourceBucket() != null
        ? Optional.of(
            new ObjectLocation(uploadControl.sourceBucket(), uploadControl.sourceObject()))
        : Optional.empty();
  }

  @Override
  public ObjectLocation fromPromotion(Promotion promotion) {
    return new ObjectLocation(promotion.destinationBucket(), promotion.destinationObject());
  }
}
