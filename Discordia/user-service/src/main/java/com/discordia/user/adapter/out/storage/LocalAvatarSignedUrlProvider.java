package com.discordia.user.adapter.out.storage;

import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/** Firmante local de desarrollo: genera URLs del propio User Service. */
@RequiredArgsConstructor
public final class LocalAvatarSignedUrlProvider implements SignedUrlProvider {
  private static final Duration TTL = Duration.ofMinutes(5);
  private static final String LOCAL_PENDING_BUCKET = "local-pending";
  private static final String LOCAL_VALIDATED_BUCKET = "local-validated";

  private final String publicBaseUrl;
  private final Clock clock;

  @Override
  public SignedUploadUrl createAvatarUploadUrl(Username owner, AvatarContentType contentType) {
    var uploadId = UUID.randomUUID();
    var object = "pending/" + uploadId;
    return new SignedUploadUrl(
        uploadId,
        url("/local-avatars/pending/" + uploadId),
        clock.instant().plus(TTL),
        Map.of("Content-Type", contentType.value()),
        LOCAL_PENDING_BUCKET,
        object);
  }

  @Override
  public SignedDownloadUrl createAvatarDownloadUrl(AvatarObject object) {
    return new SignedDownloadUrl(
        url("/local-avatars/validated/" + uploadId(object.name(), "avatars/")),
        clock.instant().plus(TTL));
  }

  @Override
  public SignedDownloadUrl createAvatarThumbnailDownloadUrl(AvatarObject object) {
    var id = uploadId(object.name(), "thumbnails/");
    if (!object.name().equals("thumbnails/" + id + ".webp")) {
      throw new IllegalArgumentException("Invalid local thumbnail reference");
    }
    return new SignedDownloadUrl(url("/local-avatars/thumbnails/" + id), clock.instant().plus(TTL));
  }

  private String url(String path) {
    var base =
        publicBaseUrl.endsWith("/")
            ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
            : publicBaseUrl;
    return base + "/api/v1/users/profiles" + path;
  }

  private static String uploadId(String object, String prefix) {
    if (!object.startsWith(prefix)) throw new IllegalArgumentException("Invalid local avatar");
    var id = object.substring(prefix.length());
    if (prefix.equals("thumbnails/") && id.endsWith(".webp")) {
      id = id.substring(0, id.length() - ".webp".length());
    }
    return UUID.fromString(id).toString();
  }
}
