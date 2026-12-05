package com.discordia.bis.adapter.in.http;

import com.discordia.bis.application.exception.AvatarReservationConflict;
import com.discordia.bis.application.exception.AvatarSigningFailure;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.usecase.avatarUrl.prepareUpload.PrepareAvatarUploadUseCase;
import com.discordia.bis.application.usecase.avatarUrl.signAvatarDownload.SignAvatarDownloadUseCase;
import com.discordia.bis.application.usecase.avatarUrl.signThumbnailDownload.SignAvatarThumbnailDownloadUseCase;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
class AvatarUrlController {
  private final PrepareAvatarUploadUseCase prepareUpload;
  private final SignAvatarDownloadUseCase signAvatarDownload;
  private final SignAvatarThumbnailDownloadUseCase signThumbnailDownload;

  @PostMapping(ContractVault.AVATAR_UPLOAD_PATH)
  ResponseEntity<Map<String, Object>> upload(
      @RequestHeader("Idempotency-Key") UUID idempotencyKey, @RequestBody UploadRequest request) {
    var grant = prepareUpload.prepare(request.owner(), idempotencyKey, request.contentType());
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            Map.of(
                "upload_id",
                grant.uploadId(),
                "method",
                "PUT",
                "url",
                grant.url().toString(),
                "headers",
                grant.headers(),
                "expires_at",
                grant.expiresAt().toString(),
                "object_reference",
                Map.of("bucket", grant.bucket(), "object", grant.object())));
  }

  @PostMapping(ContractVault.AVATAR_DOWNLOAD_PATH)
  ResponseEntity<Map<String, Object>> download(@RequestBody DownloadRequest request) {
    var grant = signAvatarDownload.handle(request.object(), request.generation());
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(Map.of("url", grant.url().toString(), "expires_at", grant.expiresAt().toString()));
  }

  @PostMapping(ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH)
  ResponseEntity<Map<String, Object>> thumbnailDownload(@RequestBody DownloadRequest request) {
    var grant = signThumbnailDownload.handle(request.object(), request.generation());
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(Map.of("url", grant.url().toString(), "expires_at", grant.expiresAt().toString()));
  }

  @ExceptionHandler({
    IllegalArgumentException.class,
    InvalidAvatarUrlRequest.class,
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.bind.ServletRequestBindingException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<Map<String, String>> invalid() {
    return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
  }

  @ExceptionHandler({AvatarReservationConflict.class, MessageConflict.class})
  ResponseEntity<Map<String, String>> conflict() {
    return error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
  }

  @ExceptionHandler(ExpiredAvatarReservation.class)
  ResponseEntity<Map<String, String>> expired() {
    return error(HttpStatus.CONFLICT, "UPLOAD_EXPIRED");
  }

  @ExceptionHandler(PersistenceFailure.class)
  ResponseEntity<Map<String, String>> reservationUnavailable() {
    return error(HttpStatus.SERVICE_UNAVAILABLE, "RESERVATION_UNAVAILABLE");
  }

  @ExceptionHandler(AvatarSigningFailure.class)
  ResponseEntity<Map<String, String>> signingUnavailable() {
    return error(HttpStatus.SERVICE_UNAVAILABLE, "SIGNING_UNAVAILABLE");
  }

  private ResponseEntity<Map<String, String>> error(HttpStatus status, String code) {
    return ResponseEntity.status(status)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("code", code));
  }

  record UploadRequest(String owner, @JsonProperty("content_type") String contentType) {}

  record DownloadRequest(String object, String generation) {}
}
