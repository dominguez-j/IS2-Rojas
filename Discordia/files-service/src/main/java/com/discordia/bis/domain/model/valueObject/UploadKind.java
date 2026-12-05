package com.discordia.bis.domain.model.valueObject;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.Getter;

/**
 * Tipo de carga que procesa BIS, con sus reglas de contenido y sus ubicaciones. El tipo se deduce
 * del nombre del objeto pendiente, porque la notificación de GCS solo trae bucket, nombre y
 * generación: `pending/<id>` es un avatar, `pending/emojis/<id>` un emoji personalizado y
 * `pending/server-icons/<id>` el ícono de un servidor.
 */
@Getter
public enum UploadKind {
  /** Foto de perfil: PNG, JPEG o WebP de hasta 5.000.000 bytes. */
  AVATAR(
      "pending/",
      "avatars/",
      Set.of(ImageFormat.PNG, ImageFormat.JPEG, ImageFormat.WEBP),
      5_000_000L),
  /** Emoji personalizado de un servidor: PNG, WebP o GIF, animados incluidos, de hasta 5 MiB. */
  EMOJI(
      "pending/emojis/",
      "emojis/",
      Set.of(ImageFormat.PNG, ImageFormat.WEBP, ImageFormat.GIF),
      5L * 1024 * 1024),
  /** Ícono de un servidor: mismas reglas que la foto de perfil, PNG, JPEG o WebP de 5.000.000. */
  SERVER_ICON(
      "pending/server-icons/",
      "server-icons/",
      Set.of(ImageFormat.PNG, ImageFormat.JPEG, ImageFormat.WEBP),
      5_000_000L);

  private static final Pattern UUID_TEXT =
      Pattern.compile(
          "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  /** Prefijo del objeto en el bucket pendiente; le sigue el UUID de la carga. */
  private final String pendingPrefix;

  /** Prefijo de la copia aprobada en el bucket validado; le sigue el UUID de la carga. */
  private final String validatedPrefix;

  /** Formatos reales que admite este tipo. */
  private final Set<ImageFormat> formats;

  /** Tamaño máximo inclusivo en bytes. */
  private final long maxBytes;

  UploadKind(
      String pendingPrefix, String validatedPrefix, Set<ImageFormat> formats, long maxBytes) {
    this.pendingPrefix = pendingPrefix;
    this.validatedPrefix = validatedPrefix;
    this.formats = formats;
    this.maxBytes = maxBytes;
  }

  /**
   * Reconoce el tipo de un objeto pendiente. Exige el prefijo exacto seguido solo del UUID, así
   * `pending/emojis/<id>` no se confunde con un avatar aunque también empiece con `pending/`.
   *
   * @param object nombre del objeto en el bucket pendiente; nulo no tiene tipo
   * @return tipo correspondiente, o vacío si el nombre no pertenece a ningún flujo
   */
  public static Optional<UploadKind> ofPendingObject(String object) {
    if (object == null) return Optional.empty();
    return Arrays.stream(values()).filter(kind -> kind.uploadIdOf(object).isPresent()).findFirst();
  }

  /**
   * Mayor tamaño admitido entre todos los tipos, para acotar una descarga antes de conocer el tipo.
   *
   * @return máximo inclusivo en bytes
   */
  public static long largestMaxBytes() {
    return Arrays.stream(values()).mapToLong(UploadKind::getMaxBytes).max().orElseThrow();
  }

  /**
   * Extrae el UUID de un objeto pendiente de este tipo.
   *
   * @param object nombre del objeto en el bucket pendiente, no nulo
   * @return UUID de la carga, o vacío si el nombre no es `prefijo + UUID`
   */
  public Optional<UUID> uploadIdOf(String object) {
    if (!object.startsWith(pendingPrefix)) return Optional.empty();
    String id = object.substring(pendingPrefix.length());
    return UUID_TEXT.matcher(id).matches() ? Optional.of(UUID.fromString(id)) : Optional.empty();
  }

  /**
   * Nombre del objeto pendiente de una carga de este tipo.
   *
   * @param uploadId UUID de la carga, no nulo
   * @return prefijo pendiente seguido del UUID
   */
  public String pendingObject(UUID uploadId) {
    return pendingPrefix + uploadId;
  }

  /**
   * Nombre de la copia aprobada de una carga de este tipo.
   *
   * @param uploadId UUID de la carga, no nulo
   * @return prefijo validado seguido del UUID
   */
  public String validatedObject(UUID uploadId) {
    return validatedPrefix + uploadId;
  }

  /**
   * Indica si el tamaño entra en el rango de este tipo.
   *
   * @param size tamaño real en bytes
   * @return true si está entre 1 y el máximo, inclusive
   */
  public boolean acceptsSize(long size) {
    return size > 0 && size <= maxBytes;
  }

  /**
   * Indica si este tipo admite el formato real detectado.
   *
   * @param format formato detectado; nulo no se admite
   * @return true si el formato está entre los del tipo
   */
  public boolean accepts(ImageFormat format) {
    return format != null && formats.contains(format);
  }

  /**
   * Indica si una carga aprobada de este tipo genera miniatura. Los emojis no: la miniatura es WebP
   * estático y un emoji animado perdería la animación.
   *
   * @return true si la familia de la carga incluye la clave de miniatura
   */
  public boolean hasThumbnail() {
    return this == AVATAR || this == SERVER_ICON;
  }
}
