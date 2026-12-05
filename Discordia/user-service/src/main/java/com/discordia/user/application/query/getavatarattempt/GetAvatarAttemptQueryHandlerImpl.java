package com.discordia.user.application.query.getavatarattempt;

import com.discordia.user.application.result.AvatarAttemptDetails;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class GetAvatarAttemptQueryHandlerImpl implements GetAvatarAttemptQueryHandler {
  private final AvatarProfileAccess access;
  private final AvatarUploadRepositoryPort uploads;

  @Override
  public AvatarAttemptDetails handle(GetAvatarAttemptQuery query) {
    var owner = new Username(query.username());
    access.requireOwner(owner, query.requesterUsername());
    var attempt =
        uploads
            .findById(query.uploadId())
            .filter(a -> a.owner().equals(owner))
            .orElseThrow(() -> new ProfileNotFoundException("Avatar attempt not found"));
    return new AvatarAttemptDetails(
        attempt.uploadId(),
        attempt.status().name(),
        attempt.statusReason(),
        attempt.requestedAt(),
        attempt.urlExpiresAt(),
        attempt.confirmationDeadline());
  }
}
