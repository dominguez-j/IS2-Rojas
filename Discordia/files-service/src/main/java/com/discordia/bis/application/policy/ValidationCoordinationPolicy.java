package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.InboxEntry;
import com.discordia.bis.application.model.valueObject.Promotion;
import com.discordia.bis.application.model.valueObject.PromotionState;
import com.discordia.bis.application.model.valueObject.UploadControl;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Reglas puras de identidad, resultado estable y reintentos de validación. */
public final class ValidationCoordinationPolicy {
  private ValidationCoordinationPolicy() {}

  public static void requireSource(UploadControl control, ImageUpload upload) {
    if (!control.uploadId().equals(upload.id())) throw new MessageConflict();
    if (control.cancelled() && control.sourceBucket() == null) return;
    var source = upload.source();
    if (!source.bucket().equals(control.sourceBucket())
        || !source.object().equals(control.sourceObject())
        || (!control.cancelled()
            && !Objects.equals(source.generation(), control.sourceGeneration())))
      throw new MessageConflict();
  }

  public static ValidationProgress progress(InboxEntry inbox, String identity, Instant now) {
    if (!MessageIdentityPolicy.fingerprint(identity).equals(inbox.payloadHash()))
      throw new MessageConflict();
    if (inbox.validationTerminal()) return ValidationProgress.TERMINAL;
    return inbox.nextAttemptAt() != null
            && inbox.nextAttemptAt().isAfter(now.truncatedTo(ChronoUnit.MICROS))
        ? ValidationProgress.RETRY
        : ValidationProgress.PROCESS;
  }

  public static Instant nextFailureAt(Instant now, int previous) {
    return now.truncatedTo(ChronoUnit.MICROS).plusSeconds(10L << previous);
  }

  public static void requireCopy(Promotion promotion, ObjectVersion version) {
    if (!promotion.destinationBucket().equals(version.bucket())
        || !promotion.destinationObject().equals(version.object())
        || (promotion.destinationGeneration() != null
            && promotion.destinationGeneration() != version.generation())
        || !(promotion.state() == PromotionState.UNCERTAIN
            || promotion.state() == PromotionState.COPIED)) throw new MessageConflict();
  }
}
