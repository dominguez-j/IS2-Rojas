package com.discordia.bis.adapter.in.http;

import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.usecase.messageUpload.download.DownloadMessageAttachmentUseCase;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.download.enabled", havingValue = "true")
final class MessageAttachmentDownloadController {
  private final DownloadMessageAttachmentUseCase download;

  @GetMapping("/api/v1/attachments/{uploadId}/download")
  ResponseEntity<Map<String, Object>> download(
      @PathVariable UUID uploadId, @RequestHeader("X-Download-Actor") String actor) {
    if (!actor.matches("[a-z0-9._-]{3,22}")) {
      return reply(HttpStatus.BAD_REQUEST, Map.of("code", "INVALID_REQUEST"));
    }
    return reply(
        HttpStatus.OK,
        Map.of(
            "url",
            download.handle(uploadId, actor).toString(),
            "expires_in",
            DownloadMessageAttachmentUseCase.VALIDITY_SECONDS));
  }

  @ExceptionHandler(AttachmentDownloadRejected.class)
  ResponseEntity<Map<String, Object>> rejected(AttachmentDownloadRejected failure) {
    var status =
        switch (failure.getReason()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case FORBIDDEN -> HttpStatus.FORBIDDEN;
          case UPLOAD_PENDING -> HttpStatus.CONFLICT;
          case DOWNLOAD_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    return reply(status, Map.of("code", failure.getReason().name()));
  }

  @ExceptionHandler(PersistenceFailure.class)
  ResponseEntity<Map<String, Object>> unavailable() {
    return reply(HttpStatus.SERVICE_UNAVAILABLE, Map.of("code", "DOWNLOAD_UNAVAILABLE"));
  }

  private static ResponseEntity<Map<String, Object>> reply(
      HttpStatus status, Map<String, Object> body) {
    return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(body);
  }
}
