package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.application.exception.ExpiredMessageUploadReservation;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.StorageOptions;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GcsMessageUploadSignerTest {
  @Test
  void signsRequiredHeadersAndObjectWithTheGcsSdk() throws Exception {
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
    try (var storage =
        StorageOptions.http().setCredentials(NoCredentials.getInstance()).build().getService()) {
      var signer = new GcsMessageUploadSigner(storage, remoteSigner, "message-files");
      var destination = new MessageUploadDestination(Optional.empty(), UUID.randomUUID());
      var id = UUID.randomUUID();
      var key = destination.objectKey(id);
      var reservation =
          new MessageUploadReservation(
              id,
              "lucia",
              UUID.randomUUID(),
              destination,
              "doc.txt",
              key,
              Instant.now().plusSeconds(60));
      var grant = signer.sign(reservation);
      assertThat(grant.url().getPath()).isEqualTo("/message-files/" + key);
      assertThat(grant.headers())
          .containsEntry("x-goog-if-generation-match", "0")
          .containsEntry("x-goog-content-length-range", "1,30000000");
      assertThat(URLDecoder.decode(grant.url().getRawQuery(), StandardCharsets.UTF_8))
          .contains(
              "X-Goog-SignedHeaders=host;x-goog-content-length-range;x-goog-if-generation-match");
      var expired =
          new MessageUploadReservation(
              id,
              "lucia",
              UUID.randomUUID(),
              destination,
              "doc.txt",
              key,
              Instant.now().minusSeconds(1));
      assertThatThrownBy(() -> signer.sign(expired))
          .isInstanceOf(ExpiredMessageUploadReservation.class);
    }
  }
}
