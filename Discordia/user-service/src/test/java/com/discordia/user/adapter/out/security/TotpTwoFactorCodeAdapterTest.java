package com.discordia.user.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.user.configuration.secrets.TwoFactorSecretVault;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TotpTwoFactorCodeAdapterTest {

  // Secreto del apéndice B del RFC 6238 ("12345678901234567890" en ASCII).
  private static final String RFC_SECRET =
      TotpTwoFactorCodeAdapter.base32Encode(
          "12345678901234567890".getBytes(StandardCharsets.US_ASCII));

  private TotpTwoFactorCodeAdapter adapter;

  @BeforeEach
  void setUp() {
    TwoFactorSecretVault vault = mock(TwoFactorSecretVault.class);
    when(vault.issuer()).thenReturn("Discordia");
    adapter = new TotpTwoFactorCodeAdapter(vault);
  }

  @Test
  void shouldMatchTheRfc6238TestVectors() {
    assertThat(TotpTestCodes.codeAt(RFC_SECRET, Instant.ofEpochSecond(59))).isEqualTo("287082");
    assertThat(TotpTestCodes.codeAt(RFC_SECRET, Instant.ofEpochSecond(1111111109)))
        .isEqualTo("081804");
    assertThat(TotpTestCodes.codeAt(RFC_SECRET, Instant.ofEpochSecond(2000000000)))
        .isEqualTo("279037");
  }

  @Test
  void shouldAcceptOneWindowOfClockDriftInEachDirection() {
    Instant now = Instant.ofEpochSecond(1111111109);
    long current = now.getEpochSecond() / 30;

    assertThat(adapter.matchingStep(RFC_SECRET, TotpTestCodes.codeAt(RFC_SECRET, now), now))
        .hasValue(current);
    assertThat(
            adapter.matchingStep(
                RFC_SECRET, TotpTestCodes.codeAt(RFC_SECRET, now.minusSeconds(30)), now))
        .hasValue(current - 1);
    assertThat(
            adapter.matchingStep(
                RFC_SECRET, TotpTestCodes.codeAt(RFC_SECRET, now.plusSeconds(30)), now))
        .hasValue(current + 1);
  }

  @Test
  void shouldRejectExpiredOrMalformedCodes() {
    Instant now = Instant.ofEpochSecond(1111111109);

    assertThat(
            adapter.matchingStep(
                RFC_SECRET, TotpTestCodes.codeAt(RFC_SECRET, now.minusSeconds(90)), now))
        .isEmpty();
    assertThat(adapter.matchingStep(RFC_SECRET, "12345", now)).isEmpty();
    assertThat(adapter.matchingStep(RFC_SECRET, "abcdef", now)).isEmpty();
    assertThat(adapter.matchingStep(RFC_SECRET, null, now)).isEmpty();
  }

  @Test
  void shouldGenerateBase32SecretsOf160Bits() {
    String secret = adapter.newSecret();

    assertThat(secret).matches("^[A-Z2-7]{32}$");
    assertThat(TotpTwoFactorCodeAdapter.base32Decode(secret)).hasSize(20);
    assertThat(adapter.newSecret()).isNotEqualTo(secret);
  }

  @Test
  void shouldRoundTripBase32() {
    byte[] data = "any bytes!".getBytes(StandardCharsets.US_ASCII);

    assertThat(TotpTwoFactorCodeAdapter.base32Decode(TotpTwoFactorCodeAdapter.base32Encode(data)))
        .isEqualTo(data);
  }

  @Test
  void shouldBuildTheProvisioningUriReadByAuthenticatorApps() {
    assertThat(adapter.provisioningUri("test user", "ABCDEF"))
        .isEqualTo(
            "otpauth://totp/Discordia:test%20user?secret=ABCDEF&issuer=Discordia"
                + "&algorithm=SHA1&digits=6&period=30");
  }

  @Test
  void shouldGenerateRecoveryCodesWithoutAmbiguousCharacters() {
    for (int i = 0; i < 50; i++) {
      assertThat(adapter.newRecoveryCode()).matches("^[a-hjkmnp-z2-9]{4}-[a-hjkmnp-z2-9]{4}$");
    }
  }
}
