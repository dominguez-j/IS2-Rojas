package com.discordia.bis.domain.model;

import com.discordia.bis.domain.exception.InvalidImageApproval;
import com.discordia.bis.domain.exception.InvalidImageRejection;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.model.valueObject.ValidationOutcome;
import com.discordia.bis.domain.policy.image.ImagePolicy;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ImageValidation {
  private final ValidationOutcome outcome;
  private final Optional<ImageFormat> format;
  private final long sizeBytes;
  private final Optional<String> reason;
  private final boolean animated;

  public static ImageValidation approved(UploadKind kind, String contentType, long sizeBytes) {
    return approved(kind, contentType, sizeBytes, false);
  }

  public static ImageValidation approved(
      UploadKind kind, String contentType, long sizeBytes, boolean animated) {
    ImagePolicy.requireApproved(kind, contentType, sizeBytes);
    var format = ImageFormat.fromContentType(contentType).orElseThrow(InvalidImageApproval::new);
    return new ImageValidation(
        ValidationOutcome.APPROVED, Optional.of(format), sizeBytes, Optional.empty(), animated);
  }

  public static ImageValidation rejected(String reason, long sizeBytes) {
    if (reason == null || reason.isBlank() || reason.length() > 200 || sizeBytes < 0) {
      throw new InvalidImageRejection();
    }
    return new ImageValidation(
        ValidationOutcome.REJECTED, Optional.empty(), sizeBytes, Optional.of(reason), false);
  }

  public Optional<String> getContentType() {
    return format.map(ImageFormat::getContentType);
  }

  public boolean isApproved() {
    return outcome == ValidationOutcome.APPROVED;
  }
}
