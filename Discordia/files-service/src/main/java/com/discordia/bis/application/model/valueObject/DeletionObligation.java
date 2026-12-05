package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.UUID;

/** Estado durable de una baja; `kind` decide la familia admitida y el contrato que la confirma. */
public record DeletionObligation(
    UUID deletionId,
    UUID uploadId,
    long latestRequestNo,
    String reason,
    DeletionRequestState state,
    Instant notBefore,
    String locations,
    UploadKind kind) {
  /**
   * @return identidad del trabajo de reconciliación para el ciclo vigente
   */
  public String reconciliationTaskKey() {
    return "reconcile:" + deletionId + ':' + latestRequestNo;
  }
}
