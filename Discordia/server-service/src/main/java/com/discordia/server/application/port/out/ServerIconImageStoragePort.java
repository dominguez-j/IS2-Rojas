package com.discordia.server.application.port.out;

import com.discordia.server.application.result.icon.SignedServerIconRead;
import com.discordia.server.application.result.icon.SignedServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.util.UUID;

/**
 * Acceso a los buckets de íconos de servidor. El binario no pasa por este servicio: el cliente lo
 * sube al bucket pendiente con una URL firmada y el servicio de imágenes lo copia al validado.
 */
public interface ServerIconImageStoragePort {

  /**
   * Firma la carga de un archivo a {@code pending/server-icons/<uploadId>}, exigiendo el tipo
   * declarado, el rango de tamaño y que el objeto no exista.
   */
  SignedServerIconUpload uploadUrl(UUID uploadId, ServerIconUploadRequest request);

  /** Firma la lectura de un objeto validado; la URL vence, por eso se firma en cada lectura. */
  SignedServerIconRead readUrl(String validatedObject);
}
