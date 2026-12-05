package com.discordia.bis.application.model.factory.promotion;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.application.model.valueObject.PromotionState;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public final class PromotionFactoryImpl implements PromotionFactory {
  @Override
  public Promotion create(BeginPromotion input, Instant now) {
    return new Promotion(
        UUID.randomUUID(),
        input.validation().upload().id(),
        input.destinationBucket(),
        input.validation().upload().destinationObject(),
        null,
        PromotionState.UNCERTAIN,
        now.truncatedTo(ChronoUnit.MICROS),
        null);
  }
}
