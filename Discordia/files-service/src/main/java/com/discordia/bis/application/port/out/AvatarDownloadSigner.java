package com.discordia.bis.application.port.out;

import com.discordia.bis.application.result.AvatarDownloadGrant;

/** Firma una generación exacta del bucket validado para descargar un avatar. */
public interface AvatarDownloadSigner {
  /**
   * @param object clave exacta de un original o miniatura del bucket validado
   * @param generation generación positiva de esa clave
   * @return URL GET efímera y su vencimiento
   * @throws com.discordia.bis.application.exception.AvatarSigningFailure si GCS no puede firmar
   */
  AvatarDownloadGrant sign(String object, long generation);
}
