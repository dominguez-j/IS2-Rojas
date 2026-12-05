package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** Valida la familia y la generación de una referencia de avatar antes de firmarla. */
public final class AvatarUrlPolicy {
  private static final Pattern THUMBNAIL =
      Pattern.compile(
          "thumbnails/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\\.webp");

  private AvatarUrlPolicy() {}

  /**
   * Exige un original aprobado con la forma avatars/&lt;upload_id&gt;.
   *
   * @param object clave recibida
   * @param generation generación decimal positiva
   * @return generación convertida a long
   * @throws InvalidAvatarUrlRequest si la clave o la generación no son válidas
   */
  public static long requireOriginal(String object, String generation) {
    if (object == null) throw new InvalidAvatarUrlRequest();
    var id = uuidAfterPrefix(object, UploadKind.AVATAR.getValidatedPrefix());
    if (id.isEmpty() || !UploadKind.AVATAR.validatedObject(id.orElseThrow()).equals(object)) {
      throw new InvalidAvatarUrlRequest();
    }
    return positiveGeneration(generation);
  }

  /**
   * Exige una miniatura con la forma thumbnails/&lt;upload_id&gt;.webp.
   *
   * @param object clave recibida
   * @param generation generación decimal positiva
   * @return generación convertida a long
   * @throws InvalidAvatarUrlRequest si la clave o la generación no son válidas
   */
  public static long requireThumbnail(String object, String generation) {
    if (object == null) throw new InvalidAvatarUrlRequest();
    var matcher = THUMBNAIL.matcher(object);
    if (!matcher.matches()
        || !ThumbnailJob.destinationObject(UUID.fromString(matcher.group(1))).equals(object)) {
      throw new InvalidAvatarUrlRequest();
    }
    return positiveGeneration(generation);
  }

  private static Optional<UUID> uuidAfterPrefix(String object, String prefix) {
    if (!object.startsWith(prefix)) return Optional.empty();
    try {
      return Optional.of(UUID.fromString(object.substring(prefix.length())));
    } catch (IllegalArgumentException invalid) {
      return Optional.empty();
    }
  }

  private static long positiveGeneration(String generation) {
    try {
      long parsed = Long.parseLong(generation);
      if (parsed < 1) throw new InvalidAvatarUrlRequest();
      return parsed;
    } catch (NumberFormatException invalid) {
      throw new InvalidAvatarUrlRequest(invalid);
    }
  }
}
