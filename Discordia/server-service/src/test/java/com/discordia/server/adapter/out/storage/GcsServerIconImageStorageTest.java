package com.discordia.server.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.configuration.EmojiStorageProperties;
import com.discordia.server.domain.exception.icon.ServerIconStorageUnavailableException;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GcsServerIconImageStorageTest {

  private static final UUID ID = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");
  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  private static final ServerIconUploadRequest PNG = new ServerIconUploadRequest("image/png", 100);

  private final Storage storage = mock(Storage.class);
  private final ServiceAccountSigner signer = mock(ServiceAccountSigner.class);

  @Test
  void signsTheUploadToThePendingServerIconFolderWithItsConditions() throws Exception {
    signs("https://storage.test/signed-put");

    var signed = adapter(properties("signer@test", null)).uploadUrl(ID, PNG);

    ArgumentCaptor<BlobInfo> blob = ArgumentCaptor.forClass(BlobInfo.class);
    verify(storage)
        .signUrl(
            blob.capture(), eq(600L), eq(TimeUnit.SECONDS), any(Storage.SignUrlOption[].class));
    assertThat(blob.getValue().getBucket()).isEqualTo("pending");
    assertThat(blob.getValue().getName()).isEqualTo("pending/server-icons/" + ID);
    assertThat(signed.url()).isEqualTo("https://storage.test/signed-put");
    assertThat(signed.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    assertThat(signed.headers())
        .containsEntry("Content-Type", "image/png")
        .containsEntry("x-goog-content-length-range", "1," + ServerIconUploadRequest.MAX_SIZE_BYTES)
        .containsEntry("x-goog-if-generation-match", "0");
  }

  @Test
  void signsReadsFromTheValidatedBucketWithTheirExpiry() throws Exception {
    signs("https://storage.test/signed-get");

    var read = adapter(properties("signer@test", null)).readUrl("server-icons/" + ID);

    assertThat(read.url()).isEqualTo("https://storage.test/signed-get");
    assertThat(read.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
  }

  @Test
  void usesPlainEmulatorUrlsWithoutSigning() {
    var emulated = adapter(properties(null, "http://localhost:4443/"));

    assertThat(emulated.uploadUrl(ID, PNG).url())
        .isEqualTo("http://localhost:4443/pending/pending/server-icons/" + ID);
    assertThat(emulated.readUrl("thumbnails/" + ID + ".webp").url())
        .isEqualTo("http://localhost:4443/validated/thumbnails/" + ID + ".webp");
  }

  @Test
  void failsWithoutConfigurationOrWhenSigningFails() {
    var missing = adapter(new EmojiStorageProperties("pending", "validated", "", null, null, null));
    assertThatThrownBy(() -> missing.uploadUrl(ID, PNG))
        .isInstanceOf(ServerIconStorageUnavailableException.class);
    assertThatThrownBy(() -> missing.readUrl("server-icons/" + ID))
        .isInstanceOf(ServerIconStorageUnavailableException.class);

    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            eq(TimeUnit.SECONDS),
            any(Storage.SignUrlOption[].class)))
        .thenThrow(new IllegalStateException("iam down"));
    var configured = adapter(properties("signer@test", null));
    assertThatThrownBy(() -> configured.uploadUrl(ID, PNG))
        .isInstanceOf(ServerIconStorageUnavailableException.class);
    assertThatThrownBy(() -> configured.readUrl("server-icons/" + ID))
        .isInstanceOf(ServerIconStorageUnavailableException.class);
  }

  private void signs(String url) throws Exception {
    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            eq(TimeUnit.SECONDS),
            any(Storage.SignUrlOption[].class)))
        .thenReturn(URI.create(url).toURL());
  }

  private GcsServerIconImageStorage adapter(EmojiStorageProperties properties) {
    return new GcsServerIconImageStorage(() -> storage, () -> signer, properties, CLOCK);
  }

  private static EmojiStorageProperties properties(String signer, String host) {
    return new EmojiStorageProperties("pending", "validated", signer, null, null, host);
  }
}
