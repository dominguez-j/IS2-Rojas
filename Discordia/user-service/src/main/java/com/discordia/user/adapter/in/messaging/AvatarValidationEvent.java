package com.discordia.user.adapter.in.messaging;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommand;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public record AvatarValidationEvent(
    @NotNull UUID event_id,
    @NotBlank @Pattern(regexp = VALIDATION_COMPLETED_PATTERN) String event_type,
    @NotNull UUID upload_id,
    @NotBlank @Pattern(regexp = VALIDATION_OUTCOME_PATTERN) String outcome,
    @NotBlank @Size(max = 222) String source_bucket,
    @NotBlank @Size(max = 1024) String source_object,
    @NotNull @Positive Long source_generation,
    @NotNull Instant uploaded_at,
    @NotNull Instant validated_at,
    String validated_bucket,
    String validated_object,
    Long validated_generation,
    String content_type,
    Long size_bytes,
    String reason) {
  public ProcessAvatarValidationCommand toCommand() {
    boolean approved = APPROVED.equals(outcome);
    return new ProcessAvatarValidationCommand(
        event_id,
        upload_id,
        new AvatarValidation(
            approved,
            new AvatarObject(source_bucket, source_object, source_generation),
            approved
                ? new AvatarObject(
                    validated_bucket,
                    validated_object,
                    validated_generation == null ? 0 : validated_generation)
                : null,
            approved ? new AvatarContentType(content_type) : null,
            size_bytes,
            uploaded_at,
            validated_at,
            reason));
  }
}
