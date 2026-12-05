package com.discordia.bis.application.port.out;

import com.discordia.bis.application.exception.InvalidServiceIdentity;

/** Verifica credenciales de servicios que se presentan ante FS. */
public interface ServiceIdentityVerifier {
  /**
   * Verifica una credencial entrante según el emisor, la audiencia y la vigencia configurados.
   *
   * @param credential credencial secreta sin el prefijo del esquema HTTP
   * @return sujeto autenticado, no vacío
   * @throws InvalidServiceIdentity si la credencial no acredita una identidad válida
   */
  String verifySubject(String credential);
}
