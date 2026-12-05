package com.discordia.user.adapter.out.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.user.adapter.out.http.FilesServiceHttpClient.DownloadGrant;
import com.discordia.user.adapter.out.http.FilesServiceHttpClient.UploadReservation;
import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.exception.FilesServiceIntegrationException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FilesServiceSignedUrlProviderTest {
  private final FilesServiceHttpClient client = mock(FilesServiceHttpClient.class);
  private final FilesServiceSignedUrlProvider provider = new FilesServiceSignedUrlProvider(client);
  private static final Username OWNER = new Username("lucia");
  private static final AvatarContentType CONTENT_TYPE = new AvatarContentType("image/png");

  @Test
  void mapsTheReservationAndBothDownloads() {
    var id = UUID.randomUUID();
    when(client.upload("lucia", "image/png"))
        .thenReturn(
            new UploadReservation(
                id,
                "https://storage.example.test/pending/" + id,
                Map.of("Content-Type", "image/png"),
                Instant.parse("2026-10-03T12:05:00Z"),
                "pending-bucket",
                "pending/" + id));
    var object = new AvatarObject("validated-bucket", "avatars/" + id, 123);
    when(client.download("avatars/" + id, 123))
        .thenReturn(new DownloadGrant("https://storage.example.test/avatars/" + id, Instant.now()));
    when(client.thumbnailDownload("thumbnails/" + id + ".webp", 456))
        .thenReturn(
            new DownloadGrant(
                "https://storage.example.test/thumbnails/" + id + ".webp", Instant.now()));

    var upload = provider.createAvatarUploadUrl(OWNER, CONTENT_TYPE);
    var download = provider.createAvatarDownloadUrl(object);
    var thumbnail =
        provider.createAvatarThumbnailDownloadUrl(
            new AvatarObject("validated-bucket", "thumbnails/" + id + ".webp", 456));

    assertThat(upload.uploadId()).isEqualTo(id);
    assertThat(upload.bucket()).isEqualTo("pending-bucket");
    assertThat(upload.objectName()).isEqualTo("pending/" + id);
    assertThat(download.url()).contains("/avatars/" + id);
    assertThat(thumbnail.url()).contains("/thumbnails/" + id + ".webp");
  }

  @Test
  void mapsIntegrationFailuresToUnavailablePorts() {
    when(client.upload("lucia", "image/png"))
        .thenThrow(new FilesServiceIntegrationException(503, "UNAVAILABLE"));
    when(client.download("avatars/source", 1))
        .thenThrow(new FilesServiceIntegrationException(503, "UNAVAILABLE"));
    when(client.thumbnailDownload("thumbnails/source.webp", 1))
        .thenThrow(new FilesServiceIntegrationException(503, "UNAVAILABLE"));

    assertThatThrownBy(() -> provider.createAvatarUploadUrl(OWNER, CONTENT_TYPE))
        .isInstanceOf(SignedUrlUnavailableException.class);
    assertThatThrownBy(
            () ->
                provider.createAvatarDownloadUrl(
                    new AvatarObject("validated-bucket", "avatars/source", 1)))
        .isInstanceOf(AvatarDownloadUnavailableException.class);
    assertThatThrownBy(
            () ->
                provider.createAvatarThumbnailDownloadUrl(
                    new AvatarObject("validated-bucket", "thumbnails/source.webp", 1)))
        .isInstanceOf(AvatarThumbnailUnavailableException.class);
  }
}
