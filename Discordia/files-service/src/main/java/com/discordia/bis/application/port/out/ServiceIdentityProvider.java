package com.discordia.bis.application.port.out;

/** Provee la credencial con la que FS se identifica ante servicios internos. */
public interface ServiceIdentityProvider {
  /**
   * Obtiene la credencial para una llamada a un destino interno de confianza.
   *
   * @return valor completo de Authorization, que el consumidor debe tratar como secreto
   * @throws RuntimeException si la identidad no está disponible
   */
  String authorizationHeader();
}
