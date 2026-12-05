package com.discordia.user.adapter.out.http;

import com.discordia.user.adapter.out.http.FilesServiceHttpClient.UploadReservation;
import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.exception.FilesServiceIntegrationException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.RequiredArgsConstructor;

/** Adaptador que delega la firma de avatares en los endpoints internos de Files Service. */
@RequiredArgsConstructor
public final class FilesServiceSignedUrlProvider implements SignedUrlProvider {
  private final FilesServiceHttpClient client;

  @Override
  public SignedUploadUrl createAvatarUploadUrl(Username owner, AvatarContentType contentType) {
    try {
      UploadReservation reservation = client.upload(owner.value(), contentType.value());
      return new SignedUploadUrl(
          reservation.uploadId(),
          reservation.url(),
          reservation.expiresAt(),
          reservation.headers(),
          reservation.bucket(),
          reservation.object());
    } catch (FilesServiceIntegrationException failure) {
      throw new SignedUrlUnavailableException(failure);
    }
  }

  @Override
  public SignedDownloadUrl createAvatarDownloadUrl(AvatarObject object) {
    try {
      var grant = client.download(object.name(), object.generation());
      return new SignedDownloadUrl(grant.url(), grant.expiresAt());
    } catch (FilesServiceIntegrationException failure) {
      throw new AvatarDownloadUnavailableException(failure);
    }
  }

  @Override
  public SignedDownloadUrl createAvatarThumbnailDownloadUrl(AvatarObject object) {
    try {
      var grant = client.thumbnailDownload(object.name(), object.generation());
      return new SignedDownloadUrl(grant.url(), grant.expiresAt());
    } catch (FilesServiceIntegrationException failure) {
      throw new AvatarThumbnailUnavailableException(failure);
    }
  }
}
