package com.discordia.bis.application.port.out;

/** Credenciales y conexiones sensibles; no registrar, serializar ni devolver al cliente. */
public interface SecretVault {
  /**
   * @return clave privada ImageKit; vacía si la generación está deshabilitada; nunca registrar
   */
  String imagekitPrivateKey();

  /**
   * @return URL de base, potencialmente con credenciales; puede estar vacía en tests aislados
   */
  String databaseUrl();

  /**
   * @return usuario de base, posiblemente vacío
   */
  String databaseUsername();

  /**
   * @return contraseña de base, posiblemente vacía
   */
  String databasePassword();

  /**
   * @return dirección del broker, potencialmente con usuario y contraseña; posiblemente vacía
   */
  String brokerAddress();

  /**
   * @return shared internal credential accepted by Messaging and Servers Service; never log
   */
  String internalServiceSecret();
}
