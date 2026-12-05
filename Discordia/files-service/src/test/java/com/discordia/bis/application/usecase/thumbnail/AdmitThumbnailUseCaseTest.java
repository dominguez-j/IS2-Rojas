package com.discordia.bis.application.usecase.thumbnail;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.discordia.bis.application.command.thumbnail.admitThumbnail.AdmitThumbnailHandler;
import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.usecase.thumbnail.admitThumbnail.AdmitThumbnailUseCaseImpl;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdmitThumbnailUseCaseTest {
  private final AdmitThumbnailHandler handler = mock(AdmitThumbnailHandler.class);
  private final AdmitThumbnailUseCaseImpl useCase = new AdmitThumbnailUseCaseImpl(handler);

  @Test
  void admitsThumbnailsForApprovedAvatars() {
    useCase.handle(approved(UploadKind.AVATAR, "pending/", "avatars/"));

    verify(handler).handle(any());
  }

  @Test
  void skipsEmojisBecauseAStaticThumbnailWouldDropTheAnimation() {
    useCase.handle(approved(UploadKind.EMOJI, "pending/emojis/", "emojis/"));

    verify(handler, never()).handle(any());
  }

  private static CompleteValidation approved(UploadKind kind, String pending, String validated) {
    var id = UUID.randomUUID();
    var request =
        new ValidateImage(
            new ImageUpload(id, new ObjectVersion("pending-bucket", pending + id, 1)),
            Instant.parse("2026-11-04T12:00:00Z"),
            "delivery");
    return new CompleteValidation(
        request,
        ImageValidation.approved(kind, "image/png", 10),
        Optional.of(new ObjectVersion("validated-bucket", validated + id, 2)));
  }
}
