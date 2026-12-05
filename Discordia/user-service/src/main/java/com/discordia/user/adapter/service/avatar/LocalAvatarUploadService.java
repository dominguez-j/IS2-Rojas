package com.discordia.user.adapter.service.avatar;

import com.discordia.user.adapter.out.storage.LocalAvatarStorage;
import com.discordia.user.adapter.out.storage.LocalAvatarThumbnailGenerator;
import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommand;
import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommandHandler;
import com.discordia.user.configuration.avatar.AvatarLocalProperties;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Simula la validación de BIS en desarrollo: guarda el archivo y lo marca aprobado. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "avatar-local.enabled", havingValue = "true")
public class LocalAvatarUploadService {
  private static final String LOCAL_VALIDATED_BUCKET = "local-validated";

  private final AvatarUploadRepositoryPort uploads;
  private final AvatarThumbnailRepositoryPort thumbnails;
  private final ProcessAvatarValidationCommandHandler validation;
  private final LocalAvatarStorage storage;
  private final LocalAvatarThumbnailGenerator thumbnailGenerator;
  private final AvatarLocalProperties properties;
  private final Clock clock;

  public void accept(UUID uploadId, String contentType, byte[] bytes) {
    var upload =
        uploads
            .findById(uploadId)
            .orElseThrow(() -> new ProfileNotFoundException("Avatar upload not found"));
    var avatarContentType = new AvatarContentType(contentType);
    long maxBytes = properties.maxBytes() == null ? 5_000_000L : properties.maxBytes();
    if (bytes.length < 1 || bytes.length > maxBytes) {
      throw new InvalidAvatarValidationException("Invalid local avatar size");
    }
    var thumbnail = thumbnailGenerator.generate(bytes);
    storage.savePending(uploadId, bytes, avatarContentType.value());
    storage.saveValidated(uploadId, bytes, avatarContentType.value());
    storage.saveThumbnail(uploadId, thumbnail.bytes(), thumbnail.contentType());

    var now = clock.instant();
    var result =
        new AvatarValidation(
            true,
            new AvatarObject(upload.pendingBucket(), upload.pendingObject(), 1),
            new AvatarObject(LOCAL_VALIDATED_BUCKET, "avatars/" + uploadId, 1),
            avatarContentType,
            (long) bytes.length,
            now,
            now,
            null);
    validation.handle(new ProcessAvatarValidationCommand(UUID.randomUUID(), uploadId, result));
    // El contrato real exige la etiqueta WebP aunque el modo local genere PNG/JPEG.
    // El archivo local conserva su MIME real en el sidecar para servirlo correctamente.
    thumbnails.save(
        AvatarThumbnail.available(
            uploadId,
            new AvatarObject(LOCAL_VALIDATED_BUCKET, "thumbnails/" + uploadId + ".webp", 1),
            new AvatarContentType("image/webp"),
            thumbnail.bytes().length,
            thumbnail.width(),
            thumbnail.height(),
            now));
  }
}
