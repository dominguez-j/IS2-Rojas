package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.application.exception.AvatarSigningFailure;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.AvatarDownloadSigner;
import com.discordia.bis.application.port.out.AvatarUploadSigner;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import com.discordia.bis.application.result.AvatarUploadGrant;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;

/** Firmante de la carga pendiente de avatar mediante IAM, sin claves Google exportadas. */
@RequiredArgsConstructor
public final class GcsAvatarUrlSigner implements AvatarUploadSigner, AvatarDownloadSigner {
  private final Storage storage;
  private final ServiceAccountSigner signer;
  private final ConfigVault config;

  @Override
  public AvatarUploadGrant sign(AvatarUploadReservation reservation) {
    long seconds =
        Math.min(
            ContractVault.AVATAR_URL_TTL_SECONDS,
            Duration.between(Instant.now(), reservation.expiresAt()).toSeconds());
    if (seconds < 1) throw new ExpiredAvatarReservation();
    var headers =
        Map.of(
            "Content-Type",
            reservation.contentType(),
            "x-goog-content-length-range",
            "1," + UploadKind.AVATAR.getMaxBytes(),
            "x-goog-if-generation-match",
            "0");
    try {
      var url =
          storage.signUrl(
              BlobInfo.newBuilder(config.pendingBucket(), reservation.objectKey())
                  .setContentType(reservation.contentType())
                  .build(),
              seconds,
              TimeUnit.SECONDS,
              Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.withExtHeaders(headers),
              Storage.SignUrlOption.signWith(signer));
      if (!Instant.now().isBefore(reservation.expiresAt())) throw new ExpiredAvatarReservation();
      return new AvatarUploadGrant(
          reservation.uploadId(),
          URI.create(url.toString()),
          headers,
          reservation.expiresAt(),
          config.pendingBucket(),
          reservation.objectKey());
    } catch (ExpiredAvatarReservation expired) {
      throw expired;
    } catch (RuntimeException failure) {
      throw new AvatarSigningFailure(failure);
    }
  }

  @Override
  public AvatarDownloadGrant sign(String object, long generation) {
    long ttl = ContractVault.AVATAR_URL_TTL_SECONDS;
    try {
      var url =
          storage.signUrl(
              BlobInfo.newBuilder(config.validatedBucket(), object).build(),
              ttl,
              TimeUnit.SECONDS,
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.withQueryParams(
                  Map.of("generation", Long.toString(generation))),
              Storage.SignUrlOption.signWith(signer));
      return new AvatarDownloadGrant(URI.create(url.toString()), Instant.now().plusSeconds(ttl));
    } catch (RuntimeException failure) {
      throw new AvatarSigningFailure(failure);
    }
  }
}
