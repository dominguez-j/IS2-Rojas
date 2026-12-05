package com.discordia.user.application.query.getavatar;

import com.discordia.user.application.port.out.*;
import com.discordia.user.application.result.*;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.*;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class GetAvatarQueryHandlerImpl implements GetAvatarQueryHandler {
  private final AvatarProfileAccess access;
  private final AvatarUploadRepositoryPort uploads;
  private final AvatarSettingsRepositoryPort settings;
  private final SignedUrlProvider signer;
  private final AvatarColor defaultColor;

  @Override
  public AvatarDetails handle(GetAvatarQuery query) {
    var owner = new Username(query.username());
    access.requireReadable(owner, query.requesterUsername());
    String color =
        settings.findByOwner(owner).map(AvatarSettings::fallbackColor).orElse(defaultColor).value();
    var current = uploads.findCurrent(owner);
    if (current.isEmpty()) return new AvatarDetails(null, null, null, color);
    var url = signer.createAvatarDownloadUrl(current.get().validation().target());
    return new AvatarDetails(
        current.get().uploadId(), url.url(), url.expiresAt(), color, current.get().crop());
  }
}
