package com.discordia.user.adapter.out.storage;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import java.net.URL;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class GcsSignedUrlProvider implements SignedUrlProvider {
  public static final long MAX_UPLOAD_BYTES =
      com.discordia.user.domain.contract.AvatarContractVault.MAX_UPLOAD_BYTES;
  private final Storage storage;
  private final ServiceAccountSigner signer;
  private final AvatarConfigVault secrets;

  @Override
  public SignedUploadUrl createAvatarUploadUrl(Username owner, AvatarContentType contentType) {
    UUID uploadId = UUID.randomUUID();
    String objectName = new StringBuilder(PENDING_PREFIX).append(uploadId).toString();
    Map<String, String> headers =
        Map.of(
            CONTENT_TYPE,
            contentType.value(),
            CONTENT_LENGTH_RANGE,
            new StringBuilder("1,").append(MAX_UPLOAD_BYTES).toString(),
            GENERATION_MATCH,
            CREATE_ONLY);
    BlobInfo blob =
        BlobInfo.newBuilder(secrets.pendingBucket(), objectName)
            .setContentType(contentType.value())
            .build();
    try {
      URL url =
          storage.signUrl(
              blob,
              secrets.signedUrlTtlSeconds(),
              TimeUnit.SECONDS,
              Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.withExtHeaders(headers),
              Storage.SignUrlOption.signWith(signer));
      return new SignedUploadUrl(
          uploadId,
          url.toString(),
          signedExpiration(url, secrets.signedUrlTtlSeconds()),
          headers,
          secrets.pendingBucket(),
          objectName);
    } catch (RuntimeException exception) {
      throw new SignedUrlUnavailableException(exception);
    }
  }

  private Instant signedExpiration(URL url, long ttlSeconds) {
    String timestamp =
        java.util.Arrays.stream(url.getQuery().split("&"))
            .filter(part -> part.startsWith(SIGNED_DATE))
            .map(part -> part.substring(SIGNED_DATE.length()))
            .findFirst()
            .orElseThrow();
    return OffsetDateTime.parse(timestamp, DateTimeFormatter.ofPattern(SIGNED_DATE_FORMAT))
        .toInstant()
        .plusSeconds(ttlSeconds);
  }

  @Override
  public SignedDownloadUrl createAvatarDownloadUrl(AvatarObject object) {
    try {
      if (!secrets.validatedBucket().equals(object.bucket()))
        throw new IllegalArgumentException("Avatar download must use the validated bucket");
      long ttlSeconds = secrets.signedUrlTtlSeconds();
      URL url =
          storage.signUrl(
              BlobInfo.newBuilder(object.bucket(), object.name()).build(),
              ttlSeconds,
              TimeUnit.SECONDS,
              Storage.SignUrlOption.httpMethod(HttpMethod.GET),
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.withQueryParams(
                  Map.of(GENERATION, Long.toString(object.generation()))),
              Storage.SignUrlOption.signWith(signer));
      return new SignedDownloadUrl(url.toString(), signedExpiration(url, ttlSeconds));
    } catch (RuntimeException exception) {
      throw new AvatarDownloadUnavailableException(exception);
    }
  }

  @Override
  public SignedDownloadUrl createAvatarThumbnailDownloadUrl(AvatarObject object) {
    try {
      if (!secrets.validatedBucket().equals(object.bucket()))
        throw new IllegalArgumentException("Avatar thumbnail must use the validated bucket");
      long ttlSeconds = Math.min(secrets.signedUrlTtlSeconds(), MAX_THUMBNAIL_URL_TTL_SECONDS);
      URL url =
          storage.signUrl(
              BlobInfo.newBuilder(object.bucket(), object.name()).build(),
              ttlSeconds,
              TimeUnit.SECONDS,
              Storage.SignUrlOption.httpMethod(HttpMethod.GET),
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.withQueryParams(
                  Map.of(GENERATION, Long.toString(object.generation()))),
              Storage.SignUrlOption.signWith(signer));
      return new SignedDownloadUrl(url.toString(), signedExpiration(url, ttlSeconds));
    } catch (RuntimeException exception) {
      throw new AvatarThumbnailUnavailableException(exception);
    }
  }
}
