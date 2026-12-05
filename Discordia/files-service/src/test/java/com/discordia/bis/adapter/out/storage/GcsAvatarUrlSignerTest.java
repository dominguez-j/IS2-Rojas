package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.StorageOptions;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GcsAvatarUrlSignerTest {
  @Test
  void signsThePendingObjectWithAvatarHeaders() throws Exception {
    ServiceAccountSigner remoteSigner =
        new ServiceAccountSigner() {
          @Override
          public String getAccount() {
            return "synthetic@synthetic.iam.gserviceaccount.com";
          }

          @Override
          public byte[] sign(byte[] bytes) {
            return new byte[] {1, 2, 3};
          }
        };
    var config = mock(ConfigVault.class);
    when(config.pendingBucket()).thenReturn("avatar-pending");
    try (var storage =
        StorageOptions.http().setCredentials(NoCredentials.getInstance()).build().getService()) {
      var signer = new GcsAvatarUrlSigner(storage, remoteSigner, config);
      var id = UUID.randomUUID();
      var reservation =
          new AvatarUploadReservation(
              id,
              "lucia",
              UUID.randomUUID(),
              "image/png",
              UploadKind.AVATAR.pendingObject(id),
              Instant.now().plusSeconds(60),
              Instant.now());

      var grant = signer.sign(reservation);

      assertThat(grant.uploadId()).isEqualTo(id);
      assertThat(grant.bucket()).isEqualTo("avatar-pending");
      assertThat(grant.object()).isEqualTo("pending/" + id);
      assertThat(grant.url().getPath()).isEqualTo("/avatar-pending/pending/" + id);
      assertThat(grant.headers())
          .containsEntry("Content-Type", "image/png")
          .containsEntry("x-goog-content-length-range", "1,5000000")
          .containsEntry("x-goog-if-generation-match", "0");
      assertThat(URLDecoder.decode(grant.url().getRawQuery(), StandardCharsets.UTF_8))
          .contains(
              "X-Goog-SignedHeaders=content-type;host;x-goog-content-length-range;x-goog-if-generation-match");
    }
  }

  @Test
  void signsTheExactGenerationInTheValidatedBucket() throws Exception {
    ServiceAccountSigner remoteSigner =
        new ServiceAccountSigner() {
          @Override
          public String getAccount() {
            return "synthetic@synthetic.iam.gserviceaccount.com";
          }

          @Override
          public byte[] sign(byte[] bytes) {
            return new byte[] {1};
          }
        };
    var config = mock(ConfigVault.class);
    when(config.validatedBucket()).thenReturn("avatar-validated");
    try (var storage =
        StorageOptions.http().setCredentials(NoCredentials.getInstance()).build().getService()) {
      var signer = new GcsAvatarUrlSigner(storage, remoteSigner, config);
      var id = UUID.randomUUID();
      var object = "avatars/" + id;

      var grant = signer.sign(object, 123456789L);

      assertThat(grant.url().getPath()).isEqualTo("/avatar-validated/" + object);
      assertThat(URLDecoder.decode(grant.url().getRawQuery(), StandardCharsets.UTF_8))
          .contains("generation=123456789");
      assertThat(grant.expiresAt()).isAfter(Instant.now());
    }
  }

  @Test
  void rejectsAnExpiredReservation() throws Exception {
    ServiceAccountSigner remoteSigner =
        new ServiceAccountSigner() {
          @Override
          public String getAccount() {
            return "synthetic@synthetic.iam.gserviceaccount.com";
          }

          @Override
          public byte[] sign(byte[] bytes) {
            return new byte[] {1};
          }
        };
    var config = mock(ConfigVault.class);
    when(config.pendingBucket()).thenReturn("avatar-pending");
    try (var storage =
        StorageOptions.http().setCredentials(NoCredentials.getInstance()).build().getService()) {
      var signer = new GcsAvatarUrlSigner(storage, remoteSigner, config);
      var id = UUID.randomUUID();
      var reservation =
          new AvatarUploadReservation(
              id,
              "lucia",
              UUID.randomUUID(),
              "image/png",
              UploadKind.AVATAR.pendingObject(id),
              Instant.now().minusSeconds(1),
              Instant.now().minusSeconds(301));

      assertThatThrownBy(() -> signer.sign(reservation))
          .isInstanceOf(ExpiredAvatarReservation.class);
    }
  }
}
