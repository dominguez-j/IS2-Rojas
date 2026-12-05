package com.discordia.user.adapter.out.security;

import com.discordia.user.application.port.out.SecretCipherPort;
import com.discordia.user.configuration.secrets.TwoFactorSecretVault;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM: además de cifrar, detecta si el valor guardado fue alterado. Cada cifrado usa un IV
 * aleatorio que se guarda delante del texto cifrado ({@code base64(iv || ciphertext)}).
 */
@Component
public class AesGcmSecretCipher implements SecretCipherPort {
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final SecretKey key;

  public AesGcmSecretCipher(TwoFactorSecretVault vault) {
    this.key = new SecretKeySpec(vault.encryptionKey(), "AES");
  }

  @Override
  public String encrypt(String plaintext) {
    byte[] iv = new byte[IV_BYTES];
    RANDOM.nextBytes(iv);
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder()
          .encodeToString(
              ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("Could not encrypt secret", exception);
    }
  }

  @Override
  public String decrypt(String ciphertext) {
    try {
      byte[] payload = Base64.getDecoder().decode(ciphertext);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES));
      byte[] plain = cipher.doFinal(payload, IV_BYTES, payload.length - IV_BYTES);
      return new String(plain, StandardCharsets.UTF_8);
    } catch (GeneralSecurityException | IllegalArgumentException exception) {
      throw new IllegalStateException("Could not decrypt secret", exception);
    }
  }
}
