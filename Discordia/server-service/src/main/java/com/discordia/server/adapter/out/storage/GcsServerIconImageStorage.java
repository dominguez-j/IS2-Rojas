package com.discordia.server.adapter.out.storage;

import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.discordia.server.application.result.icon.SignedServerIconRead;
import com.discordia.server.application.result.icon.SignedServerIconUpload;
import com.discordia.server.configuration.EmojiStorageProperties;
import com.discordia.server.domain.exception.icon.ServerIconStorageUnavailableException;
import com.discordia.server.domain.model.ServerIconUploadRequest;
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
 * Firma las URLs de los íconos con V4, igual que las de emojis y avatares. La de carga exige el
 * tipo declarado, el rango de tamaño y que el objeto no exista ({@code if-generation-match: 0}),
 * así el cliente no puede subir otra cosa ni pisar un archivo.
 */
public class GcsServerIconImageStorage implements ServerIconImageStoragePort {

  static final String PENDING_PREFIX = "pending/server-icons/";

  private final Supplier<Storage> storage;
  private final Supplier<ServiceAccountSigner> signer;
  private final EmojiStorageProperties properties;
  private final Clock clock;

  public GcsServerIconImageStorage(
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
  public SignedServerIconUpload uploadUrl(UUID uploadId, ServerIconUploadRequest request) {
    requireConfigured();
    String object = PENDING_PREFIX + uploadId;
    Map<String, String> headers =
        Map.of(
            "Content-Type",
            request.contentType(),
            "x-goog-content-length-range",
            "1," + ServerIconUploadRequest.MAX_SIZE_BYTES,
            "x-goog-if-generation-match",
            "0");
    var expiresAt = clock.instant().plus(properties.uploadTtl());
    if (properties.emulated()) {
      return new SignedServerIconUpload(
          emulatorUrl(properties.pendingBucket(), object), headers, expiresAt);
    }
    try {
      var url =
          storage
              .get()
              .signUrl(
                  BlobInfo.newBuilder(properties.pendingBucket(), object)
                      .setContentType(request.contentType())
                      .build(),
                  properties.uploadTtl().toSeconds(),
                  TimeUnit.SECONDS,
                  Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                  Storage.SignUrlOption.withV4Signature(),
                  Storage.SignUrlOption.withExtHeaders(headers),
                  Storage.SignUrlOption.signWith(signer.get()));
      return new SignedServerIconUpload(url.toString(), headers, expiresAt);
    } catch (RuntimeException exception) {
      throw new ServerIconStorageUnavailableException(
          "Could not sign the server icon upload", exception);
    }
  }

  @Override
  public SignedServerIconRead readUrl(String validatedObject) {
    requireConfigured();
    var expiresAt = clock.instant().plus(properties.readTtl());
    if (properties.emulated()) {
      return new SignedServerIconRead(
          emulatorUrl(properties.validatedBucket(), validatedObject), expiresAt);
    }
    try {
      var url =
          storage
              .get()
              .signUrl(
                  BlobInfo.newBuilder(properties.validatedBucket(), validatedObject).build(),
                  properties.readTtl().toSeconds(),
                  TimeUnit.SECONDS,
                  Storage.SignUrlOption.httpMethod(HttpMethod.GET),
                  Storage.SignUrlOption.withV4Signature(),
                  Storage.SignUrlOption.signWith(signer.get()));
      return new SignedServerIconRead(url.toString(), expiresAt);
    } catch (RuntimeException exception) {
      throw new ServerIconStorageUnavailableException(
          "Could not sign the server icon image", exception);
    }
  }

  private void requireConfigured() {
    if (!properties.configured()) {
      throw new ServerIconStorageUnavailableException("Server icon storage is not configured");
    }
  }

  private String emulatorUrl(String bucket, String object) {
    String base = properties.host().replaceAll("/+$", "");
    String path = URLEncoder.encode(object, StandardCharsets.UTF_8).replace("%2F", "/");
    return base + "/" + bucket + "/" + path;
  }
}
