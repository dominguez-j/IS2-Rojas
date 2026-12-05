package com.discordia.user.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.user.configuration.secrets.TwoFactorSecretVault;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AesGcmSecretCipherTest {

  private AesGcmSecretCipher cipher;

  @BeforeEach
  void setUp() {
    cipher = new AesGcmSecretCipher(vaultWithKey((byte) 7));
  }

  @Test
  void shouldDecryptWhatItEncrypts() {
    String ciphertext = cipher.encrypt("JBSWY3DPEHPK3PXP");

    assertThat(ciphertext).doesNotContain("JBSWY3DPEHPK3PXP");
    assertThat(cipher.decrypt(ciphertext)).isEqualTo("JBSWY3DPEHPK3PXP");
  }

  @Test
  void shouldUseAFreshIvOnEveryEncryption() {
    assertThat(cipher.encrypt("same")).isNotEqualTo(cipher.encrypt("same"));
  }

  @Test
  void shouldRejectTamperedCiphertext() {
    byte[] payload = Base64.getDecoder().decode(cipher.encrypt("JBSWY3DPEHPK3PXP"));
    payload[payload.length - 1] ^= 1;

    assertThatThrownBy(() -> cipher.decrypt(Base64.getEncoder().encodeToString(payload)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void shouldNotDecryptWithAnotherKey() {
    String ciphertext = cipher.encrypt("JBSWY3DPEHPK3PXP");
    AesGcmSecretCipher other = new AesGcmSecretCipher(vaultWithKey((byte) 8));

    assertThatThrownBy(() -> other.decrypt(ciphertext)).isInstanceOf(IllegalStateException.class);
  }

  private static TwoFactorSecretVault vaultWithKey(byte fill) {
    byte[] key = new byte[32];
    java.util.Arrays.fill(key, fill);
    TwoFactorSecretVault vault = mock(TwoFactorSecretVault.class);
    when(vault.encryptionKey()).thenReturn(key);
    return vault;
  }
}
