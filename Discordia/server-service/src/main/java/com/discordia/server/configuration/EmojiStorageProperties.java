package com.discordia.server.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Buckets de imágenes de emojis, compartidos con el servicio de imágenes: el cliente sube al
 * pendiente y el servicio de imágenes copia lo aprobado al validado. {@code signerServiceAccount}
 * firma las URLs mediante impersonación. Con {@code host} se usa un emulador (p. ej.
 * fake-gcs-server) y las URLs van sin firma, porque el emulador no la verifica.
 */
@ConfigurationProperties(prefix = "emojis.storage")
public record EmojiStorageProperties(
    String pendingBucket,
    String validatedBucket,
    String signerServiceAccount,
    Duration uploadTtl,
    Duration readTtl,
    String host) {

  public EmojiStorageProperties {
    uploadTtl = uploadTtl == null ? Duration.ofMinutes(10) : uploadTtl;
    readTtl = readTtl == null ? Duration.ofHours(1) : readTtl;
  }

  public boolean emulated() {
    return host != null && !host.isBlank();
  }

  /** Hay buckets y una forma de firmar (cuenta de servicio o emulador). */
  public boolean configured() {
    return !blank(pendingBucket)
        && !blank(validatedBucket)
        && (emulated() || !blank(signerServiceAccount));
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
