package com.discordia.user.contract;

import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/** URLs describe the HTTP contract; they do not authorize real storage operations. */
@RequiredArgsConstructor
public final class ContractSignedUrlProvider implements SignedUrlProvider {
  private final AvatarConfigVault secrets;

  @Override
  public SignedUploadUrl createAvatarUploadUrl(Username owner, AvatarContentType contentType) {
    UUID id = UUID.randomUUID();
    String object = "pending/" + id;
    return new SignedUploadUrl(
        id,
        "https://storage.example.test/" + object,
        Instant.now().plusSeconds(300),
        Map.of(
            "Content-Type",
            contentType.value(),
            "x-goog-content-length-range",
            "1,5000000",
            "x-goog-if-generation-match",
            "0"),
        secrets.pendingBucket(),
        object);
  }

  @Override
  public SignedDownloadUrl createAvatarDownloadUrl(AvatarObject object) {
    return new SignedDownloadUrl(
        "https://storage.example.test/" + object.name() + "?generation=" + object.generation(),
        Instant.now().plusSeconds(300));
  }

  @Override
  public SignedDownloadUrl createAvatarThumbnailDownloadUrl(AvatarObject object) {
    return new SignedDownloadUrl(
        "https://storage.example.test/thumbnails/"
            + object.name().substring(object.name().lastIndexOf('/') + 1)
            + "?generation="
            + object.generation(),
        Instant.now().plusSeconds(300));
  }
}
