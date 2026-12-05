package com.discordia.user.configuration.secrets;

import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;

/** Acceso infraestructural a credenciales de Google; nunca expone claves o tokens como texto. */
public interface AvatarSecretVault {
  /**
   * Obtiene credenciales por Application Default Credentials, sin leer archivos del proyecto.
   *
   * @return credenciales destinadas a los adaptadores de firma
   * @throws IOException si el entorno no dispone de credenciales
   */
  GoogleCredentials googleCredentials() throws IOException;
}
