package com.discordia.bis.application.usecase.validation.validateImage;

import com.discordia.bis.application.exception.InvalidValidationRequest;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.domain.model.ImageUpload;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Entrada del flujo para una generación finalizada de GCS. uploadedAt proviene de timeCreated del
 * objeto, no de la recepción ni del publishTime de Pub/Sub; messageId identifica solo la entrega.
 *
 * @param upload intento y versión exacta de origen, no nulos
 * @param uploadedAt creación de esa generación GCS, no nula; se trunca a microsegundos
 * @param messageId ID no vacío de la entrega Pub/Sub
 * @param claim vacío durante admisión; reclamo durable para ejecutar en el worker
 */
public record ValidateImage(
    ImageUpload upload, Instant uploadedAt, String messageId, Optional<TaskClaim> claim) {
  public ValidateImage(ImageUpload upload, Instant uploadedAt, String messageId) {
    this(upload, uploadedAt, messageId, Optional.empty());
  }

  /**
   * @param task reclamo no nulo que se comprobará contra la base al ejecutar
   * @return la misma entrada asociada al reclamo que autoriza su ejecución
   */
  public ValidateImage claimedBy(TaskClaim task) {
    return new ValidateImage(upload, uploadedAt, messageId, Optional.of(task));
  }

  /**
   * Comprueba los datos obligatorios y normaliza uploadedAt a la precisión persistida.
   *
   * @throws InvalidValidationRequest si falta algún dato obligatorio o messageId está vacío
   */
  public ValidateImage {
    if (upload == null
        || uploadedAt == null
        || messageId == null
        || messageId.isBlank()
        || claim == null) {
      throw new InvalidValidationRequest();
    }
    uploadedAt = uploadedAt.truncatedTo(ChronoUnit.MICROS);
  }

  /**
   * Identifica la operación de validación por bucket, clave y generación exacta. Se usa como
   * inbox.operation_key y outbox.result_key; no depende del ID de transporte ni de la fecha. No
   * accede a la base ni a GCS.
   *
   * @return validation:bucket:objeto:generación
   */
  public String operationKey() {
    var source = upload.source();
    return "validation:" + source.bucket() + ':' + source.object() + ':' + source.generation();
  }

  /**
   * Construye los datos cuya huella se guarda en inbox.payload_hash: operationKey y uploadedAt
   * normalizado. Una entrega con la misma clave y otro timeCreated se considera contradictoria
   * cuando ya existe el recibo; no se crea una segunda operación. messageId se excluye para admitir
   * reentregas con IDs de transporte distintos. No tiene efectos de persistencia.
   *
   * @return operationKey:uploadedAt, con fecha UTC a precisión de microsegundos
   */
  public String identity() {
    return operationKey() + ':' + uploadedAt;
  }
}
