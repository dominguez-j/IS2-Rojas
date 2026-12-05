package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.StorageOptions;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class GcsMessageAttachmentDownloadSignerTest {
  @Test
  void signsExactGenerationAndForcesDownloadWithSanitizedName() throws Exception {
    var signer =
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
      var url =
          new GcsMessageAttachmentDownloadSigner(storage, signer)
              .sign(
                  new ObjectVersion("message-files", "server-files/channel/object", 42),
                  "path/\r\narchivo.pdf");
      assertThat(url.getPath()).isEqualTo("/message-files/server-files/channel/object");
      assertThat(URLDecoder.decode(url.getRawQuery(), StandardCharsets.UTF_8))
          .contains(
              "generation=42",
              "X-Goog-Expires=300",
              "response-content-disposition=attachment;",
              "archivo.pdf",
              "response-content-type=application/octet-stream")
          .doesNotContain("\r", "\n", "path/");
    }
  }
}
