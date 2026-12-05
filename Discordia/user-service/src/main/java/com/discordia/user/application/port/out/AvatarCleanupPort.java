package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.AvatarUpload;

/**
 * Registra la obligación de eliminar objetos de un intento retirado o rechazado y su solicitud para
 * BIS. Se utiliza al procesar resultados, vencer intentos o ejecutar DELETE de avatar.
 */
public interface AvatarCleanupPort {
  /**
   * Reutiliza una obligación no retirada del mismo upload si existe, preservando IDs históricos. Si
   * no existe, construye una baja por upload_id, con not_before igual al vencimiento de la URL PUT
   * más el margen configurado, y guarda obligación y solicitud v3 en avatar_outbox. No exige
   * resultado, archivo ni generación conocidos. Repetir la llamada no crea otro mensaje.
   *
   * <p>El llamador debe mantener el bloqueo del propietario y una transacción que incluya también
   * los cambios del intento. Este método no abre esa transacción, no publica al broker y no elimina
   * archivos de GCS. La baja lógica de la cuenta no constituye una causa de limpieza.
   *
   * @param avatarUploadToCleanUp intento descartado en estado REJECTED o EXPIRED, con motivo de
   *     baja
   * @throws IllegalArgumentException si el intento no fue descartado
   */
  void recordAvatarDeletionAndEnqueueRequest(AvatarUpload avatarUploadToCleanUp);
}
