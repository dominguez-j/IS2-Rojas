package com.discordia.user.domain.modelService.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import java.time.Instant;
import java.util.Optional;

/**
 * Ejecuta la decisión de dominio al consumir AvatarValidationCompleted.v1 enviado por BIS:
 * incorpora el resultado al intento de carga y determina si reemplaza el avatar vigente del
 * propietario. El handler consulta los registros y bloquea al propietario antes de invocarlo. Este
 * servicio no consulta GCS, no guarda registros ni genera mensajes de baja.
 */
public interface AvatarSelectionService {
  /**
   * Comprueba las referencias de origen y destino del resultado, lo aplica al intento y determina
   * su estado final. Un rechazo queda REJECTED. Una aprobación puede quedar VALID o EXPIRED por
   * reemplazo, cancelación explícita o vencimiento definitivo. La baja lógica de la cuenta no
   * interviene en la selección.
   *
   * <p>Una aprobación nueva pasa a VALID si todavía no venció, la secuencia no fue cancelada y,
   * además, no existe avatar vigente o esta secuencia supera la del vigente. Si esa aprobación
   * reemplaza un avatar existente, devuelve el anterior marcado EXPIRED/SUPERSEDED. El orden de
   * llegada del evento no decide la selección. El bucket de destino lo garantiza FS; este servicio
   * comprueba la forma de la clave aprobada.
   *
   * <p>Un resultado idéntico al ya registrado devuelve el intento sin otra transición ni retiro del
   * avatar anterior. Al alcanzar el plazo sin resultado, cancela definitivamente el intento. El
   * resultado tardío se conserva sin restaurarlo ni desplazar el vigente. Una cancelación previa
   * conserva su motivo y su marca; el handler debe registrar la baja por upload_id.
   *
   * @param uploadAttemptReceivingValidation intento registrado al autorizar el PUT a GCS; puede
   *     estar sin confirmar, vencido, cancelado o tener un resultado previo
   * @param imageValidationResultReceivedFromBis resultado convertido desde el evento de BIS por el
   *     listener: aprobación o rechazo, referencia y generación de origen, fechas y, si fue
   *     aprobado, referencia y generación de destino, MIME real y tamaño; un rechazo incluye su
   *     motivo
   * @param currentApprovedAvatarUpload avatar VALID del mismo propietario antes de aplicar este
   *     evento, o Optional.empty() si todavía no tiene uno
   * @param ownerAvatarPreferences preferencias del mismo propietario; removedThroughSequence indica
   *     hasta qué secuencia se cancelaron cargas mediante DELETE de avatar; vacío si no se
   *     registraron preferencias
   * @param validationResultReceivedAt hora obtenida después de bloquear al propietario; permite
   *     comprobar el plazo sin depender de la ejecución del job ni consultar un reloj externo
   * @return intento con el resultado aplicado y, sólo si se reemplaza un avatar vigente, el intento
   *     anterior marcado SUPERSEDED; el handler debe guardar los cambios
   * @throws InvalidAvatarValidationException si el origen no coincide con la carga registrada, el
   *     destino aprobado no tiene la forma autorizada o contradice un resultado previamente
   *     registrado
   * @throws IllegalStateException si se intenta retirar un avatar anterior que no está VALID
   */
  AvatarSelectionAfterValidation applyValidationResultAndDetermineCurrentAvatar(
      AvatarUpload uploadAttemptReceivingValidation,
      AvatarValidation imageValidationResultReceivedFromBis,
      Optional<AvatarUpload> currentApprovedAvatarUpload,
      Optional<AvatarSettings> ownerAvatarPreferences,
      Instant validationResultReceivedAt);

  /**
   * Cambios que el handler del evento de validación debe persistir en su transacción.
   *
   * @param uploadAttemptAfterValidation intento que recibió el evento, con su estado y referencias
   *     de validación; si el resultado era idéntico al existente, es el mismo intento recibido
   * @param previousCurrentAvatarMarkedAsSuperseded avatar anterior marcado EXPIRED/SUPERSEDED
   *     cuando esta aprobación lo reemplaza; vacío en rechazo, cancelación o repetición
   */
  record AvatarSelectionAfterValidation(
      AvatarUpload uploadAttemptAfterValidation,
      Optional<AvatarUpload> previousCurrentAvatarMarkedAsSuperseded) {}
}
