package com.discordia.bis.adapter.out.persistence;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.command.validation.prepareValidation.PrepareValidation;
import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.command.validation.recordValidationFailure.RecordValidationFailure;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.ValidationTaskCodec;
import com.discordia.bis.application.result.ValidationFailureResult;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.beginPromotion.BeginPromotionUseCase;
import com.discordia.bis.application.usecase.validation.completeValidation.CompleteValidationUseCase;
import com.discordia.bis.application.usecase.validation.prepareValidation.PrepareValidationUseCase;
import com.discordia.bis.application.usecase.validation.recordMalformedEvent.RecordMalformedEventUseCase;
import com.discordia.bis.application.usecase.validation.recordPromotion.RecordPromotionUseCase;
import com.discordia.bis.application.usecase.validation.recordValidationFailure.RecordValidationFailureUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Acceso de pruebas a casos de uso reales; no contiene reglas ni realiza persistencia propia. */
class ValidationOperations {
  private final JpaPersistenceFixture fixture;
  private final Map<String, TaskClaim> claims = new ConcurrentHashMap<>();

  ValidateImage claimed(ValidateImage input) {
    fixture.bean(AdmitValidationUseCase.class).handle(input);
    var tasks = fixture.bean(TaskRepository.class);
    var current = claims.get(input.operationKey());
    if (current == null
        || tasks.getByIdAndTokenIfOwned(current.taskId(), current.token()).isEmpty()) {
      for (var claim :
          tasks.claimTasksWithKind(
              Set.of(TaskKind.VALIDATE_IMAGE), 256, "test-validation", Duration.ofMinutes(2))) {
        var entry = fixture.bean(ValidationTaskCodec.class).decode(claim.payload());
        claims.put(entry.operationKey(), claim);
      }
    }
    return Optional.ofNullable(claims.get(input.operationKey()))
        .map(input::claimedBy)
        .orElse(input);
  }

  ValidationOperations(JpaPersistenceFixture fixture) {
    this.fixture = fixture;
  }

  ValidationProgress prepare(ValidateImage command) {
    return fixture
        .bean(PrepareValidationUseCase.class)
        .handle(new PrepareValidation(claimed(command)))
        .progress();
  }

  Optional<UUID> beginPromotion(ValidateImage command, String bucket) {
    return fixture
        .bean(BeginPromotionUseCase.class)
        .handle(new BeginPromotion(claimed(command), bucket))
        .promotionId();
  }

  void copied(UUID id, ObjectVersion destination) {
    fixture.bean(RecordPromotionUseCase.class).handle(new RecordPromotion(id, destination));
  }

  boolean complete(
      ValidateImage command, ImageValidation result, Optional<ObjectVersion> destination) {
    return fixture
        .bean(CompleteValidationUseCase.class)
        .handle(new CompleteValidation(claimed(command), result, destination))
        .applied();
  }

  ValidationFailureResult failed(ValidateImage command) {
    return fixture
        .bean(RecordValidationFailureUseCase.class)
        .handle(new RecordValidationFailure(claimed(command)));
  }

  void malformed(String message, String hash) {
    fixture.bean(RecordMalformedEventUseCase.class).handle(message, hash);
  }
}
