package com.discordia.server.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.configuration.EmojiStorageProperties;
import com.discordia.server.domain.exception.emoji.EmojiStorageUnavailableException;
import com.discordia.server.domain.model.EmojiUpload;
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

class GcsEmojiImageStorageTest {

  private static final UUID ID = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");
  private static final Instant NOW = Instant.parse("2026-11-04T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  private static final EmojiUpload GIF = new EmojiUpload("image/gif", 100);

  private final Storage storage = mock(Storage.class);
  private final ServiceAccountSigner signer = mock(ServiceAccountSigner.class);

  @Test
  void signsTheUploadToThePendingEmojiFolderWithItsConditions() throws Exception {
    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            eq(TimeUnit.SECONDS),
            any(Storage.SignUrlOption[].class)))
        .thenReturn(URI.create("https://storage.test/signed-put").toURL());

    var signed = adapter(properties("signer@test", null)).uploadUrl(ID, GIF);

    ArgumentCaptor<BlobInfo> blob = ArgumentCaptor.forClass(BlobInfo.class);
    org.mockito.Mockito.verify(storage)
        .signUrl(
            blob.capture(), eq(600L), eq(TimeUnit.SECONDS), any(Storage.SignUrlOption[].class));
    assertThat(blob.getValue().getBucket()).isEqualTo("pending");
    assertThat(blob.getValue().getName()).isEqualTo("pending/emojis/" + ID);
    assertThat(signed.url()).isEqualTo("https://storage.test/signed-put");
    assertThat(signed.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    assertThat(signed.headers())
        .containsEntry("Content-Type", "image/gif")
        .containsEntry("x-goog-content-length-range", "1," + EmojiUpload.MAX_SIZE_BYTES)
        .containsEntry("x-goog-if-generation-match", "0");
  }

  @Test
  void signsReadsFromTheValidatedBucket() throws Exception {
    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            eq(TimeUnit.SECONDS),
            any(Storage.SignUrlOption[].class)))
        .thenReturn(URI.create("https://storage.test/signed-get").toURL());

    assertThat(adapter(properties("signer@test", null)).readUrl("emojis/" + ID))
        .isEqualTo("https://storage.test/signed-get");
  }

  @Test
  void usesPlainEmulatorUrlsWithoutSigning() {
    var emulated = adapter(properties(null, "http://localhost:4443/"));

    assertThat(emulated.uploadUrl(ID, GIF).url())
        .isEqualTo("http://localhost:4443/pending/pending/emojis/" + ID);
    assertThat(emulated.readUrl("emojis/" + ID))
        .isEqualTo("http://localhost:4443/validated/emojis/" + ID);
  }

  @Test
  void failsWithoutBucketsOrSigner() {
    var missing = adapter(new EmojiStorageProperties("pending", "validated", "", null, null, null));

    assertThatThrownBy(() -> missing.uploadUrl(ID, GIF))
        .isInstanceOf(EmojiStorageUnavailableException.class);
    assertThatThrownBy(() -> missing.readUrl("emojis/" + ID))
        .isInstanceOf(EmojiStorageUnavailableException.class);
  }

  @Test
  void translatesSigningFailures() {
    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            eq(TimeUnit.SECONDS),
            any(Storage.SignUrlOption[].class)))
        .thenThrow(new IllegalStateException("iam down"));

    assertThatThrownBy(() -> adapter(properties("signer@test", null)).uploadUrl(ID, GIF))
        .isInstanceOf(EmojiStorageUnavailableException.class);
  }

  private GcsEmojiImageStorage adapter(EmojiStorageProperties properties) {
    return new GcsEmojiImageStorage(() -> storage, () -> signer, properties, CLOCK);
  }

  private static EmojiStorageProperties properties(String signer, String host) {
    return new EmojiStorageProperties("pending", "validated", signer, null, null, host);
  }
}
