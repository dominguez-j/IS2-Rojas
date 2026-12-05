package com.discordia.user.adapter.out.storage;

import static com.discordia.user.AvatarVaultTestFixtures.avatarVault;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.StorageOptions;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GcsSignedUrlProviderTest {
  private final ServiceAccountSigner signer = mock(ServiceAccountSigner.class);
  private final GcsSignedUrlProvider provider =
      new GcsSignedUrlProvider(
          StorageOptions.newBuilder()
              .setCredentials(NoCredentials.getInstance())
              .build()
              .getService(),
          signer,
          avatarVault());

  @Test
  void signsVersionSpecificDownloadAndNeverSignsAnotherBucket() {
    when(signer.getAccount()).thenReturn("signer@example.iam.gserviceaccount.com");
    when(signer.sign(any())).thenReturn(new byte[256]);
    var download =
        provider.createAvatarDownloadUrl(new AvatarObject("test-validated", "avatars/unique", 42));
    assertThat(download.url())
        .contains(
            "/test-validated/avatars/unique",
            "generation=42",
            "X-Goog-Expires=300",
            "GOOG4-RSA-SHA256");
    assertThat(download.expiresAt()).isAfter(java.time.Instant.now());
    assertThrows(
        AvatarDownloadUnavailableException.class,
        () ->
            provider.createAvatarDownloadUrl(
                new AvatarObject("other-bucket", "avatars/unique", 42)));
    doThrow(new IllegalStateException("IAM failure")).when(signer).sign(any());
    assertThrows(
        AvatarDownloadUnavailableException.class,
        () ->
            provider.createAvatarDownloadUrl(
                new AvatarObject("test-validated", "avatars/unique", 42)));
  }

  @Test
  void signsThumbnailWithCappedTtlAndRejectsForeignBucketOrSigningFailure() {
    when(signer.getAccount()).thenReturn("signer@example.iam.gserviceaccount.com");
    when(signer.sign(any())).thenReturn(new byte[256]);
    var cappedProvider =
        new GcsSignedUrlProvider(
            StorageOptions.newBuilder()
                .setCredentials(NoCredentials.getInstance())
                .build()
                .getService(),
            signer,
            avatarVault(900));
    var thumbnail =
        cappedProvider.createAvatarThumbnailDownloadUrl(
            new AvatarObject("test-validated", "thumbnails/unique.webp", 42));
    assertThat(thumbnail.url())
        .contains("/test-validated/thumbnails/unique.webp", "generation=42", "X-Goog-Expires=300");
    assertThat(thumbnail.expiresAt()).isAfter(java.time.Instant.now());
    assertThrows(
        AvatarThumbnailUnavailableException.class,
        () ->
            cappedProvider.createAvatarThumbnailDownloadUrl(
                new AvatarObject("other-bucket", "thumbnails/unique.webp", 42)));
    doThrow(new IllegalStateException("IAM failure")).when(signer).sign(any());
    var failure =
        assertThrows(
            AvatarThumbnailUnavailableException.class,
            () ->
                cappedProvider.createAvatarThumbnailDownloadUrl(
                    new AvatarObject("test-validated", "thumbnails/unique.webp", 42)));
    assertThat(failure.getMessage()).doesNotContain("IAM failure");
  }

  @Test
  void generatesV4PutWithMandatoryHeadersAndUniquePendingObject() {
    when(signer.getAccount()).thenReturn("signer@example.iam.gserviceaccount.com");
    when(signer.sign(any())).thenReturn(new byte[256]);
    var first =
        provider.createAvatarUploadUrl(
            new Username("testuser"), new AvatarContentType("image/png"));
    var second =
        provider.createAvatarUploadUrl(
            new Username("testuser"), new AvatarContentType("image/jpeg"));
    String timestamp = first.url().split("X-Goog-Date=")[1].split("&")[0];
    assertThat(first.expiresAt())
        .isEqualTo(
            OffsetDateTime.parse(timestamp, DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssX"))
                .toInstant()
                .plusSeconds(300));
    assertThat(first.url())
        .contains(
            "/test-pending/pending/" + first.uploadId(),
            "X-Goog-Algorithm=GOOG4-RSA-SHA256",
            "X-Goog-Expires=300",
            "X-Goog-Signature=");
    assertThat(first.headers())
        .containsEntry("Content-Type", "image/png")
        .containsEntry("x-goog-content-length-range", "1,5000000")
        .containsEntry("x-goog-if-generation-match", "0");
    assertThat(second.uploadId()).isNotEqualTo(first.uploadId());
    assertThat(second.headers()).containsEntry("Content-Type", "image/jpeg");
    var payload = ArgumentCaptor.forClass(byte[].class);
    verify(signer, times(2)).sign(payload.capture());
    assertThat(new String(payload.getValue(), StandardCharsets.UTF_8))
        .startsWith("GOOG4-RSA-SHA256\n");
    assertThat(first.url())
        .contains("content-type", "x-goog-content-length-range", "x-goog-if-generation-match");
    String signedHeaders =
        java.util.Arrays.stream(first.url().split("[?&]"))
            .filter(part -> part.startsWith("X-Goog-SignedHeaders="))
            .map(
                part ->
                    java.net.URLDecoder.decode(
                        part.substring("X-Goog-SignedHeaders=".length()), StandardCharsets.UTF_8))
            .findFirst()
            .orElseThrow();
    assertThat(signedHeaders)
        .isEqualTo("content-type;host;x-goog-content-length-range;x-goog-if-generation-match");
    assertThrows(
        UnsupportedOperationException.class,
        () -> first.headers().put("Content-Type", "text/plain"));
  }

  @Test
  void wrapsSigningFailureWithoutExposingCredentials() {
    when(signer.getAccount()).thenReturn("signer@example.iam.gserviceaccount.com");
    when(signer.sign(any())).thenThrow(new IllegalStateException("sensitive provider detail"));
    var failure =
        assertThrows(
            SignedUrlUnavailableException.class,
            () ->
                provider.createAvatarUploadUrl(
                    new Username("testuser"), new AvatarContentType("image/png")));
    assertThat(failure.getMessage()).doesNotContain("sensitive provider detail");
    assertThat(failure.getCause()).isInstanceOf(IllegalStateException.class);
  }
}
