package com.discordia.user.application.port.out;

import java.net.URI;

/** Obtiene un ID token de servicio para un destino HTTPS autorizado. */
public interface ServiceIdentityTokenProvider {
  /**
   * Devuelve un token vigente para la audiencia indicada, reutilizándolo hasta un margen antes de
   * vencer.
   *
   * @param audience origen HTTPS del servicio destino
   * @return ID token de Google
   * @throws com.discordia.user.application.exception.ServiceIdentityUnavailableException si no se
   *     puede obtener o renovar la identidad
   */
  String idTokenFor(URI audience);
}
