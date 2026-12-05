package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.DeletionWork;

/**
 * Puerto de cierre físico de las ubicaciones de la carga cancelada. Conserva marcadores permanentes
 * para bloquear cargas/copias tardías.
 */
public interface DeletionStorage {
  /**
   * Para una obligación cancelada instala o recupera marcadores de cero bytes en toda la familia.
   * Reemplaza imágenes propias con precondición de generación sin dejar libre la clave; procedencia
   * ajena o carreras fallan. Una excepción puede dejar efectos parciales recuperables.
   *
   * @param work obligación no nula del intento cancelado
   */
  void fence(DeletionWork work);

  /**
   * Exige marcadores vivos válidos del mismo upload en todas las ubicaciones. Los comprueba antes y
   * después de borrar versiones autorizadas de las claves exactas, sin fijar sus generaciones.
   * Conserva marcadores; ausencia de versión es éxito idempotente. No afecta otros uploads ni purga
   * retención del proveedor.
   *
   * @param work obligación no nula del intento cancelado
   */
  void deleteAuthorizedVersions(DeletionWork work);
}
