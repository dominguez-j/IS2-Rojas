package com.discordia.bis.adapter.in.http;

import com.discordia.bis.application.exception.ExpiredMessageUploadReservation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.MessageUploadSigningFailure;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.usecase.messageUpload.prepare.PrepareMessageUploadUseCase;
import com.discordia.bis.application.usecase.messageUpload.readStatus.ReadMessageUploadStatusUseCase;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.enabled", havingValue = "true")
class MessageUploadController {
  private final PrepareMessageUploadUseCase prepare;
  private final ReadMessageUploadStatusUseCase uploadStatus;

  @PostMapping("/internal/v1/message-uploads")
  ResponseEntity<Map<String, Object>> reserve(
      @RequestHeader("Idempotency-Key") UUID key, @RequestBody ReservationRequest request) {
    if (request.destination() == null
        || request.actorId() == null
        || !request.actorId().matches("[a-z0-9._-]{3,22}")) throw new IllegalArgumentException();
    var grant =
        prepare.prepare(
            request.actorId(), key, request.destination().toDestination(), request.filename());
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
                grant.expiresAt().toString()));
  }

  @GetMapping("/internal/v1/message-uploads/{uploadId}")
  ResponseEntity<Map<String, String>> status(
      @PathVariable UUID uploadId, @RequestHeader("X-Upload-Actor") String actor) {
    if (!actor.matches("[a-z0-9._-]{3,22}")) throw new IllegalArgumentException();
    return uploadStatus
        .handle(uploadId, actor)
        .map(
            status ->
                ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("status", status.name())))
        .orElseGet(() -> error(HttpStatus.NOT_FOUND, "UPLOAD_NOT_FOUND"));
  }

  @ExceptionHandler({
    IllegalArgumentException.class,
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.bind.ServletRequestBindingException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<Map<String, String>> invalid() {
    return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
  }

  @ExceptionHandler(MessageConflict.class)
  ResponseEntity<Map<String, String>> conflict() {
    return error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
  }

  @ExceptionHandler(ExpiredMessageUploadReservation.class)
  ResponseEntity<Map<String, String>> expired() {
    return error(HttpStatus.CONFLICT, "UPLOAD_EXPIRED");
  }

  @ExceptionHandler({PersistenceFailure.class, MessageUploadSigningFailure.class})
  ResponseEntity<Map<String, String>> unavailable() {
    return error(HttpStatus.SERVICE_UNAVAILABLE, "RESERVATION_UNAVAILABLE");
  }

  private ResponseEntity<Map<String, String>> error(HttpStatus status, String code) {
    return ResponseEntity.status(status)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("code", code));
  }

  record ReservationRequest(
      @JsonProperty("actor_id") String actorId, DestinationRequest destination, String filename) {}

  record DestinationRequest(
      String type,
      @JsonProperty("server_id") UUID serverId,
      @JsonProperty("channel_id") UUID channelId,
      @JsonProperty("conversation_id") UUID conversationId) {
    MessageUploadDestination toDestination() {
      if ("CHANNEL".equals(type)
          && serverId != null
          && channelId != null
          && conversationId == null) {
        return new MessageUploadDestination(Optional.of(serverId), channelId);
      }
      if ("DM".equals(type) && serverId == null && channelId == null && conversationId != null) {
        return new MessageUploadDestination(Optional.empty(), conversationId);
      }
      throw new IllegalArgumentException();
    }
  }
}
