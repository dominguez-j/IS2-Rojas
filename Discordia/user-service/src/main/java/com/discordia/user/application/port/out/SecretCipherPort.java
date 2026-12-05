package com.discordia.user.application.port.out;

/**
 * Cifrado reversible de secretos. El secreto TOTP no puede hashearse como una contraseña porque el
 * servicio necesita leerlo para calcular el código esperado.
 */
public interface SecretCipherPort {
  String encrypt(String plaintext);

  String decrypt(String ciphertext);
}
