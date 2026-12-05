package com.discordia.bis.application.usecase.validation.recordPromotion;

import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.port.out.PromotionRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.port.out.UploadControlRepository;
import com.discordia.bis.application.result.CommandCompletedResult;
import com.discordia.bis.application.usecase.deletion.admitKnownReconciliation.AdmitKnownReconciliationUseCase;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Registra la versión copiada después de bloquear su carga; conserva CLEANED ante respuestas
 * tardías.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class RecordPromotionUseCaseImpl implements RecordPromotionUseCase {
  private final TransactionManager transactions;
  private final UploadControlRepository uploads;
  private final PromotionRepository promotions;
  private final Optional<AdmitKnownReconciliationUseCase> reconciliation;

  @Override
  public CommandCompletedResult handle(RecordPromotion input) {

    transactions.mutate(
        () -> {
          var uploadId =
              promotions.findUploadId(input.promotionId()).orElseThrow(MessageConflict::new);
          var control = uploads.lockById(uploadId).orElseThrow(MessageConflict::new);
          var promotion = promotions.getById(input.promotionId()).orElseThrow(MessageConflict::new);
          var copied = promotion.recordCopy(input.destination(), control.cancelled());
          if (copied != promotion) {
            promotions.save(copied);
            if (control.cancelled()) reconciliation.ifPresent(usecase -> usecase.handle(uploadId));
          }
        });
    return new CommandCompletedResult();
  }
}
