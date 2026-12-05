package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.exception.SourceBucketDenied;
import com.discordia.bis.support.*;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.NoCredentials;
import com.google.cloud.storage.StorageOptions;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class GcsThumbnailSourceSignerTest {
  @Test
  void signsGenerationSpecificGetWithManagedSignerAndRejectsOtherBuckets() throws Exception {
    var config = TestVaults.config("pending-bucket", "validated-bucket");
    when(config.thumbnailSignedUrlTtl()).thenReturn(Duration.ofMinutes(10));
    var signer =
        new ServiceAccountSigner() {
          @Override
          public String getAccount() {
            return "synthetic@synthetic.iam.gserviceaccount.com";
          }

          @Override
          public byte[] sign(byte[] value) {
            assertThat(new String(value, StandardCharsets.UTF_8)).startsWith("GOOG4-RSA-SHA256");
            return new byte[] {1, 2, 3, 4};
          }
        };
    try (var storage =
        StorageOptions.http().setCredentials(NoCredentials.getInstance()).build().getService()) {
      var adapter = new GcsThumbnailSourceSigner(storage, signer, config);
      var job = ThumbnailSamples.job();
      var url = adapter.sign(job.source());
      assertThat(url.getHost()).isEqualTo("storage.googleapis.com");
      assertThat(url.getRawPath()).isEqualTo("/validated-bucket/" + job.source().object());
      assertThat(url.getRawQuery()).contains("generation=202");
      assertThat(url.getRawQuery().toLowerCase(Locale.ROOT))
          .contains("x-goog-signature=", "x-goog-expires=600");
      assertThatThrownBy(() -> adapter.sign(job.original())).isInstanceOf(SourceBucketDenied.class);
    }
  }
}
