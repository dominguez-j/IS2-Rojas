package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import java.util.Optional;
import java.util.UUID;

public record PromotionResult(Optional<UUID> promotionId) {
  public PromotionResult {
    if (promotionId == null) throw new InvalidOperationResult();
  }
}
