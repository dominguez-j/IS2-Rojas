package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.policy.DeletionRequestPolicy;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.Builder;

/**
 * Solicitud numerada de eliminar la familia completa de una carga, sin referencias del proveedor.
 * El tipo de carga lo fija la cola por la que llegó, no un campo del mensaje.
 */
@Builder(toBuilder = true)
public record DeletionRequest(
    UUID eventId,
    UUID deletionId,
    long requestNo,
    UUID uploadId,
    String reason,
    Instant notBefore,
    UploadKind kind) {
  public DeletionRequest {
    DeletionRequestPolicy.requireIdentity(
        eventId, deletionId, requestNo, uploadId, reason, notBefore, kind);
    notBefore = notBefore.truncatedTo(ChronoUnit.MICROS);
  }

  /**
   * Identidad del contenido; las reentregas conservan el evento y una nueva ejecución cambia su
   * número. El tipo solo se antepone a los que no son avatar, para que la huella ya persistida de
   * una baja de avatar no cambie y su reentrega no se tome como conflicto.
   */
  public String identity() {
    return (kind == UploadKind.AVATAR ? "" : kind.name() + ':')
        + deletionId
        + ':'
        + uploadId
        + ':'
        + requestNo
        + ':'
        + notBefore
        + ':'
        + reason.length()
        + ':'
        + reason;
  }
}
