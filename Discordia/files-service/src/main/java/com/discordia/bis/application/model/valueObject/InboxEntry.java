package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.policy.ValidationCoordinationPolicy;
import com.discordia.bis.application.port.out.ConfigVault;
import java.time.Instant;
import lombok.Builder;

@Builder(toBuilder = true)
public record InboxEntry(
    String operationKey,
    String eventId,
    String payloadHash,
    InboxState state,
    int technicalFailures,
    String result,
    Instant recordedAt,
    Instant nextAttemptAt) {
  /**
   * @param identity identidad recibida
   * @param now reloj durable a microsegundos
   * @return progreso de esta validación, conservando su resultado terminal
   */
  public ValidationProgress validationProgress(String identity, Instant now) {
    return ValidationCoordinationPolicy.progress(this, identity, now);
  }

  /**
   * @param payload resultado JSON ya serializado
   * @return recibo completado, conservando identidad y contador de fallos
   */
  public InboxEntry completeValidation(String payload) {
    if (validationTerminal()) return this;
    return toBuilder().state(InboxState.COMPLETED).result(payload).nextAttemptAt(null).build();
  }

  /**
   * @return si el resultado, la cancelación o el agotamiento impiden registrar otro resultado
   */
  public boolean validationTerminal() {
    return state == InboxState.COMPLETED
        || state == InboxState.CANCELLED
        || technicalFailures >= ConfigVault.TECHNICAL_ATTEMPT_LIMIT;
  }

  /**
   * @return recibo cancelado solo si todavía era FAILED; conserva resultados terminales
   */
  public InboxEntry cancelValidation() {
    return state == InboxState.FAILED || state == InboxState.ADMITTED
        ? toBuilder().state(InboxState.CANCELLED).nextAttemptAt(null).build()
        : this;
  }

  /**
   * @param now reloj durable
   * @return fallo siguiente con presupuesto de cinco y backoff; no representa rechazo de contenido
   */
  public InboxEntry failValidation(Instant now) {
    if (validationTerminal()) return this;
    return toBuilder()
        .state(InboxState.FAILED)
        .technicalFailures(Math.min(ConfigVault.TECHNICAL_ATTEMPT_LIMIT, technicalFailures + 1))
        .nextAttemptAt(ValidationCoordinationPolicy.nextFailureAt(now, technicalFailures))
        .build();
  }
}
