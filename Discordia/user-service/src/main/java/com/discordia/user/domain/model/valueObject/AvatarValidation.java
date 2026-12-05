package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarApprovedImagePolicy;
import com.discordia.user.domain.policy.avatar.AvatarRejectionPolicy;
import com.discordia.user.domain.policy.avatar.AvatarValidationDatesPolicy;
import java.time.Instant;
import java.util.Objects;

public record AvatarValidation(
    boolean approved,
    AvatarObject source,
    AvatarObject target,
    AvatarContentType contentType,
    Long sizeBytes,
    Instant uploadedAt,
    Instant validatedAt,
    String reason) {
  public AvatarValidation {
    AvatarValidationDatesPolicy.run(source != null, uploadedAt, validatedAt);
    AvatarApprovedImagePolicy.run(approved, target != null, contentType != null, sizeBytes);
    AvatarRejectionPolicy.run(approved, target != null, reason);
  }

  public boolean sameResult(AvatarValidation other) {
    return approved == other.approved
        && source.equals(other.source)
        && Objects.equals(target, other.target)
        && Objects.equals(contentType, other.contentType)
        && Objects.equals(sizeBytes, other.sizeBytes)
        && Objects.equals(reason, other.reason);
  }
}
