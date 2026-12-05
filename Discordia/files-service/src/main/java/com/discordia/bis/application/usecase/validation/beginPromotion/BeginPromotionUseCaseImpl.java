package com.discordia.bis.application.usecase.validation.beginPromotion;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.model.factory.promotion.PromotionFactory;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.PromotionRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.PromotionResult;
import com.discordia.bis.application.usecase.validation.resolveValidationState.ResolveValidationStateUseCase;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Comprueba el estado e inserta el intento de copia antes de GCS, en un único commit. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class BeginPromotionUseCaseImpl implements BeginPromotionUseCase {
  private final TransactionManager transactions;
  private final ResolveValidationStateUseCase state;
  private final PromotionFactory factory;
  private final PromotionRepository promotions;
  private final TimeProvider clock;

  @Override
  public PromotionResult handle(BeginPromotion input) {
    return transactions.transact(
        () -> {
          if (state.handle(input.validation()).progress() != ValidationProgress.PROCESS)
            return new PromotionResult(Optional.empty());
          var promotion = factory.create(input, clock.now());
          promotions.save(promotion);
          return new PromotionResult(Optional.of(promotion.promotionId()));
        });
  }
}
