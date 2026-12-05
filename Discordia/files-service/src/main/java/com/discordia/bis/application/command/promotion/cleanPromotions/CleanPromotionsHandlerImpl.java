package com.discordia.bis.application.command.promotion.cleanPromotions;

import com.discordia.bis.application.port.out.PromotionRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class CleanPromotionsHandlerImpl implements CleanPromotionsHandler {
  private final PromotionRepository promotionRepository;

  @Override
  public void handle(UUID uploadId) {
    this.promotionRepository.cleanPromotionsWithId(uploadId);
  }
}
