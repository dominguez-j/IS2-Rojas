package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.UUID;

public final class DeletionRequestPolicy {
  private DeletionRequestPolicy() {}

  public static void requireIdentity(
      UUID event,
      UUID deletion,
      long sequence,
      UUID upload,
      String reason,
      Instant notBefore,
      UploadKind kind) {
    if (event == null
        || deletion == null
        || sequence < 1
        || upload == null
        || reason == null
        || reason.isBlank()
        || reason.length() > 200
        || notBefore == null
        || kind == null) {
      throw new InvalidDeletionRequest();
    }
  }
}
