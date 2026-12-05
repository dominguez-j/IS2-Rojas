package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.out.storage.LocalAvatarStorage;
import com.discordia.user.adapter.service.avatar.LocalAvatarUploadService;
import com.discordia.user.configuration.avatar.AvatarLocalProperties;
import com.discordia.user.domain.exception.InvalidAvatarContentTypeException;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/profiles/local-avatars")
@ConditionalOnProperty(name = "avatar-local.enabled", havingValue = "true")
@RequiredArgsConstructor
public class LocalAvatarController {
  private final LocalAvatarUploadService uploads;
  private final LocalAvatarStorage storage;
  private final AvatarLocalProperties properties;

  @PutMapping("/pending/{uploadId}")
  ResponseEntity<Void> upload(
      @PathVariable UUID uploadId,
      @RequestHeader(value = "Content-Type", required = false) String contentType,
      @RequestBody byte[] bytes) {
    if (contentType == null || contentType.isBlank()) {
      return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).build();
    }
    long maxBytes = properties.maxBytes() == null ? 5_000_000L : properties.maxBytes();
    if (bytes.length > maxBytes) return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
    var mediaType = MediaType.parseMediaType(contentType);
    uploads.accept(uploadId, mediaType.getType() + "/" + mediaType.getSubtype(), bytes);
    return ResponseEntity.ok().build();
  }

  @GetMapping("/validated/{uploadId}")
  ResponseEntity<byte[]> validated(@PathVariable UUID uploadId) {
    return storage
        .readValidated(uploadId)
        .map(file -> response(file.contentType(), file.bytes()))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @GetMapping("/thumbnails/{uploadId}")
  ResponseEntity<byte[]> thumbnail(@PathVariable UUID uploadId) {
    return storage
        .readThumbnail(uploadId)
        .map(file -> response(file.contentType(), file.bytes()))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  private static ResponseEntity<byte[]> response(String contentType, byte[] bytes) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(contentType))
        .body(bytes);
  }

  @ExceptionHandler(ProfileNotFoundException.class)
  ResponseEntity<Void> missing() {
    return ResponseEntity.notFound().build();
  }

  @ExceptionHandler(InvalidAvatarContentTypeException.class)
  ResponseEntity<Void> unsupported() {
    return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).build();
  }

  @ExceptionHandler({InvalidAvatarValidationException.class, IllegalArgumentException.class})
  ResponseEntity<Void> invalid() {
    return ResponseEntity.unprocessableEntity().build();
  }

  @ExceptionHandler(LocalAvatarStorage.LocalAvatarStorageException.class)
  ResponseEntity<Void> storageFailure() {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
  }
}
