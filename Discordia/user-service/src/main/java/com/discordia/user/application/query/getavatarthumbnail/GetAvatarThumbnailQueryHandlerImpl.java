package com.discordia.user.application.query.getavatarthumbnail;

import com.discordia.user.application.port.out.AvatarThumbnailFeature;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.AvatarThumbnailDetails;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Lee y firma la miniatura del avatar vigente sin abrir una transacción. */
@Service
@RequiredArgsConstructor
public final class GetAvatarThumbnailQueryHandlerImpl implements GetAvatarThumbnailQueryHandler {
  private final AvatarProfileAccess access;
  private final AvatarUploadRepositoryPort uploads;
  private final AvatarSettingsRepositoryPort settings;
  private final AvatarThumbnailRepositoryPort thumbnails;
  private final SignedUrlProvider signer;
  private final AvatarColor defaultColor;
  private final AvatarThumbnailFeature feature;

  @Override
  public AvatarThumbnailDetails handle(GetAvatarThumbnailQuery query) {
    var owner = new Username(query.username());
    access.requireReadable(owner, query.requesterUsername());
    String color =
        settings.findByOwner(owner).map(AvatarSettings::fallbackColor).orElse(defaultColor).value();
    var current = uploads.findCurrent(owner);
    if (current.isEmpty())
      return new AvatarThumbnailDetails(null, null, null, null, null, null, color);
    var upload = current.get();
    if (!feature.enabled())
      return new AvatarThumbnailDetails(
          upload.uploadId(), null, null, null, null, upload.crop(), color);
    var thumbnail = thumbnails.findById(upload.uploadId()).filter(AvatarThumbnail::isServable);
    if (thumbnail.isEmpty())
      return new AvatarThumbnailDetails(
          upload.uploadId(), null, null, null, null, upload.crop(), color);
    var signed = signer.createAvatarThumbnailDownloadUrl(thumbnail.get().output());
    return new AvatarThumbnailDetails(
        upload.uploadId(),
        signed.url(),
        signed.expiresAt(),
        thumbnail.get().width(),
        thumbnail.get().height(),
        upload.crop(),
        color);
  }
}
