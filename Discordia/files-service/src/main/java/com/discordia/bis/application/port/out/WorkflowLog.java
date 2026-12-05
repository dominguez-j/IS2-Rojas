package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import java.util.UUID;

/**
 * Logs sanitizados: éxitos después del commit y descartados en rollback. No sustituyen estado
 * durable ni crean trazas.
 */
public interface WorkflowLog {
  /**
   * Registra que la preparación permite inspeccionar la imagen, antes de leer GCS. No afirma
   * aprobación, promoción ni commit y no expone nombres de buckets u objetos.
   *
   * @param validation solicitud no nula cuya preparación devolvió PROCESS
   */
  void validationStarted(ValidateImage validation);

  /**
   * Registra el inicio de una copia con promoción previamente persistida, sin afirmar éxito.
   *
   * @param validation solicitud no nula y aprobada por el inspector
   * @param promotionId identidad no nula de la promoción durable
   */
  void promotionStarted(ValidateImage validation, UUID promotionId);

  /**
   * Registra que GCS devolvió una copia válida y su generación quedó registrada en base. No implica
   * que la aprobación final o su publicación hayan terminado.
   *
   * @param validation solicitud no nula de la copia
   * @param promotionId identidad no nula de la promoción registrada
   */
  void promotionRecorded(ValidateImage validation, UUID promotionId);

  /**
   * Solicita log tras commit de baja consolidada; no registra cuerpos ni URLs.
   *
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   */
  void deletionCompleted(TaskClaim claim);

  /**
   * Registra fallo de baja ya contabilizado; exhausted refleja la base. Usa tipo/código seguros,
   * sin mensajes externos ni stack.
   *
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   * @param failure fallo no nulo; se extraen campos sanitizados y origen de aplicación, sin
   *     imprimir mensajes externos ni el stack completo
   * @param exhausted true solo si la base confirmó el agotamiento del ciclo
   */
  void deletionFailed(TaskClaim claim, RuntimeException failure, boolean exhausted);

  /**
   * Solicita log tras commit del resultado creado; no se repite por duplicados.
   *
   * @param validation validación no nula del archivo
   * @param result resultado de contenido no nulo
   */
  void validationCompleted(ValidateImage validation, ImageValidation result);

  /**
   * Registra fallo técnico ya contabilizado; exhausted refleja la base. No imprime contenido o
   * excepción externa.
   *
   * @param validation validación no nula del archivo
   * @param failure fallo no nulo; se extraen campos sanitizados y origen de aplicación, sin
   *     imprimir mensajes externos ni el stack completo
   * @param exhausted true solo si la base confirmó el agotamiento del ciclo
   */
  void validationFailed(ValidateImage validation, RuntimeException failure, boolean exhausted);

  /**
   * Solicita log tras commit del envío confirmado; no afirma procesamiento del consumidor.
   *
   * @param event evento persistido; si es Optional, contenedor no nulo
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   */
  void publicationConfirmed(PendingEvent event, TaskClaim claim);

  /**
   * Registra fallo de envío ya contabilizado; exhausted refleja la base. No imprime payload o
   * excepción externa.
   *
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   * @param failure fallo no nulo; se extraen campos sanitizados y origen de aplicación, sin
   *     imprimir mensajes externos ni el stack completo
   * @param exhausted true solo si la base confirmó el agotamiento del ciclo
   */
  void publicationFailed(TaskClaim claim, RuntimeException failure, boolean exhausted);

  /**
   * Registra un fallo de miniatura cuyo estado durable ya fue confirmado, con explicación
   * sanitizada del proveedor. No afirma que haya reintento ni que el ciclo esté agotado.
   *
   * @param claim reclamo no nulo usado para correlacionar la tarea
   * @param failure fallo no nulo; nunca se imprime su mensaje externo ni stack
   * @param stage etapa fija de ejecución en la que falló el intento
   */
  void thumbnailFailed(TaskClaim claim, RuntimeException failure, String stage);
}
