package com.discordia.server.adapter.out.storage;

import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.discordia.server.application.result.emoji.SignedEmojiUpload;
import com.discordia.server.configuration.EmojiStorageProperties;
import com.discordia.server.domain.exception.emoji.EmojiStorageUnavailableException;
import com.discordia.server.domain.model.EmojiUpload;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Firma las URLs de los buckets de emojis con V4, igual que las de los avatares. La de carga exige
 * el tipo declarado, el rango de tamaño y que el objeto no exista ({@code if-generation-match: 0}),
 * así el cliente no puede subir otra cosa ni pisar un archivo.
 */
public class GcsEmojiImageStorage implements EmojiImageStoragePort {

  static final String PENDING_PREFIX = "pending/emojis/";

  private final Supplier<Storage> storage;
  private final Supplier<ServiceAccountSigner> signer;
  private final EmojiStorageProperties properties;
  private final Clock clock;

  public GcsEmojiImageStorage(
      Supplier<Storage> storage,
      Supplier<ServiceAccountSigner> signer,
      EmojiStorageProperties properties,
      Clock clock) {
    this.storage = storage;
    this.signer = signer;
    this.properties = properties;
    this.clock = clock;
  }

  @Override
  public SignedEmojiUpload uploadUrl(UUID emojiId, EmojiUpload upload) {
    requireConfigured();
    String object = PENDING_PREFIX + emojiId;
    Map<String, String> headers =
        Map.of(
            "Content-Type",
            upload.contentType(),
            "x-goog-content-length-range",
            "1," + EmojiUpload.MAX_SIZE_BYTES,
            "x-goog-if-generation-match",
            "0");
    var expiresAt = clock.instant().plus(properties.uploadTtl());
    if (properties.emulated()) {
      return new SignedEmojiUpload(
          emulatorUrl(properties.pendingBucket(), object), headers, expiresAt);
    }
    try {
      var url =
          storage
              .get()
              .signUrl(
                  BlobInfo.newBuilder(properties.pendingBucket(), object)
                      .setContentType(upload.contentType())
                      .build(),
                  properties.uploadTtl().toSeconds(),
                  TimeUnit.SECONDS,
                  Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                  Storage.SignUrlOption.withV4Signature(),
                  Storage.SignUrlOption.withExtHeaders(headers),
                  Storage.SignUrlOption.signWith(signer.get()));
      return new SignedEmojiUpload(url.toString(), headers, expiresAt);
    } catch (RuntimeException exception) {
      throw new EmojiStorageUnavailableException("Could not sign the emoji upload", exception);
    }
  }

  @Override
  public String readUrl(String imageObject) {
    requireConfigured();
    if (properties.emulated()) {
      return emulatorUrl(properties.validatedBucket(), imageObject);
    }
    try {
      return storage
          .get()
          .signUrl(
              BlobInfo.newBuilder(properties.validatedBucket(), imageObject).build(),
              properties.readTtl().toSeconds(),
              TimeUnit.SECONDS,
              Storage.SignUrlOption.httpMethod(HttpMethod.GET),
              Storage.SignUrlOption.withV4Signature(),
              Storage.SignUrlOption.signWith(signer.get()))
          .toString();
    } catch (RuntimeException exception) {
      throw new EmojiStorageUnavailableException("Could not sign the emoji image", exception);
    }
  }

  private void requireConfigured() {
    if (!properties.configured()) {
      throw new EmojiStorageUnavailableException("Emoji storage is not configured");
    }
  }

  private String emulatorUrl(String bucket, String object) {
    String base = properties.host().replaceAll("/+$", "");
    String path = URLEncoder.encode(object, StandardCharsets.UTF_8).replace("%2F", "/");
    return base + "/" + bucket + "/" + path;
  }
}
