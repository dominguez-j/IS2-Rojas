package com.discordia.bis.adapter.service;

import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import java.util.UUID;

/**
 * Delegador a {@link com.discordia.bis.application.port.in.ImageValidationApplicationService}.
 * Conserva precondiciones, resultados y excepciones; no agrega ACK, hilos, transacciones ni reglas.
 */
public interface ImageValidationAdapterService {
  /**
   * Despierta el despacho después del commit de admisión.
   *
   * @param taskId identidad durable
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  void wakeValidation(UUID taskId);

  /**
   * Procesa la entrega interna con un permiso de ejecución reservado.
   *
   * @param taskId identidad durable
   * @throws RuntimeException si falla la ejecución o el confirm de la señal sucesora
   */
  void executeValidation(UUID taskId);

  /**
   * Programa el respaldo periódico del despacho por LavinMQ.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  PollingRegistrationResult startValidationRecovery();

  /**
   * Admite inbox y tarea en una transacción; no inspecciona ni accede a GCS.
   *
   * @param request entrada válida de Pub/Sub
   * @return admisión confirmada o duplicado; permite ACK sin esperar procesamiento
   * @throws RuntimeException si no se pudo confirmar la admisión
   */
  ValidationAdmissionResult admit(ValidateImage request);

  /**
   * Procesa la generación exacta fuera de transacciones largas. Un resultado de contenido consolida
   * resultado, inbox y outbox antes de retornar TERMINAL. También son terminales duplicados,
   * cancelados y ciclos agotados; RETRY indica trabajo no consolidado o reclamo obsoleto; no
   * solicita reentrega Pub/Sub. No publica el outbox aquí.
   *
   * @param request solicitud validada con reclamo, no nula
   * @return progreso durable del procesamiento
   */
  ValidationResult validate(ValidateImage request);

  /**
   * Registra ID y huella de una entrega malformada como fallo terminal antes de su ACK; no genera
   * rechazo de imagen.
   *
   * @param messageId ID no nulo de la entrega Pub/Sub
   * @param fingerprint huella SHA-256 no nula del mensaje
   */
  void recordMalformed(String messageId, String fingerprint);
}
