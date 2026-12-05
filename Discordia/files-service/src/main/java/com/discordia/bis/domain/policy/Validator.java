package com.discordia.bis.domain.policy;

import com.discordia.bis.domain.exception.ImageInspectionRejected;

/**
 * Paso de validación sobre una entrada; su retorno normal acredita la regla.
 *
 * @param <T> tipo fijo de entrada compartido por los pasos de la cadena
 */
@FunctionalInterface
public interface Validator<T> {
  /**
   * Comprueba una regla. Un contexto de inspección puede incorporar hechos descubiertos; una
   * entrada inmutable conserva su valor. No convierte fallas técnicas en rechazos.
   *
   * @param input valor no nulo que se valida
   * @throws ImageInspectionRejected ante un negativo concluyente; corta las reglas posteriores
   * @throws RuntimeException ante una falla técnica; el orquestador debe preservarla como tal
   */
  void validate(T input);
}
