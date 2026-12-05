package com.discordia.user.adapter.out.security;

import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.configuration.secrets.TwoFactorSecretVault;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * TOTP según RFC 6238 con los parámetros que asumen Google Authenticator y similares: HMAC-SHA1, 6
 * dígitos y ventanas de 30 segundos. El código es {@code HMAC(secreto, ventana)} truncado, así que
 * la app y el servicio lo calculan por separado sin comunicarse.
 */
@Component
@RequiredArgsConstructor
public class TotpTwoFactorCodeAdapter implements TwoFactorCodePort {
  static final int SECRET_BYTES = 20;
  static final long PERIOD_SECONDS = 30;
  static final int DIGITS = 6;
  private static final int ALLOWED_DRIFT_STEPS = 1;
  private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  // Sin i, l, o, 0 ni 1 para que el código impreso no se confunda al tipearlo.
  private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
  private static final Pattern CODE = Pattern.compile("^\\d{" + DIGITS + "}$");
  private static final SecureRandom RANDOM = new SecureRandom();

  private final TwoFactorSecretVault vault;

  @Override
  public String newSecret() {
    byte[] secret = new byte[SECRET_BYTES];
    RANDOM.nextBytes(secret);
    return base32Encode(secret);
  }

  @Override
  public String provisioningUri(String accountName, String secret) {
    String issuer = encode(vault.issuer());
    return "otpauth://totp/"
        + issuer
        + ":"
        + encode(accountName)
        + "?secret="
        + secret
        + "&issuer="
        + issuer
        + "&algorithm=SHA1&digits="
        + DIGITS
        + "&period="
        + PERIOD_SECONDS;
  }

  @Override
  public OptionalLong matchingStep(String secret, String code, Instant now) {
    if (code == null || !CODE.matcher(code).matches()) {
      return OptionalLong.empty();
    }
    byte[] key = base32Decode(secret);
    byte[] supplied = code.getBytes(StandardCharsets.US_ASCII);
    long current = Math.floorDiv(now.getEpochSecond(), PERIOD_SECONDS);
    for (long step = current - ALLOWED_DRIFT_STEPS; step <= current + ALLOWED_DRIFT_STEPS; step++) {
      byte[] expected = codeAt(key, step).getBytes(StandardCharsets.US_ASCII);
      if (MessageDigest.isEqual(expected, supplied)) {
        return OptionalLong.of(step);
      }
    }
    return OptionalLong.empty();
  }

  @Override
  public String newRecoveryCode() {
    StringBuilder code = new StringBuilder(9);
    for (int i = 0; i < 8; i++) {
      if (i == 4) {
        code.append('-');
      }
      code.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
    }
    return code.toString();
  }

  static String codeAt(byte[] key, long step) {
    try {
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec(key, "HmacSHA1"));
      byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
      int offset = hash[hash.length - 1] & 0x0f;
      int binary =
          ((hash[offset] & 0x7f) << 24)
              | ((hash[offset + 1] & 0xff) << 16)
              | ((hash[offset + 2] & 0xff) << 8)
              | (hash[offset + 3] & 0xff);
      int otp = binary % (int) Math.pow(10, DIGITS);
      return String.format(Locale.ROOT, "%0" + DIGITS + "d", otp);
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("HmacSHA1 is not available", exception);
    }
  }

  static String base32Encode(byte[] data) {
    StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
    int buffer = 0;
    int bits = 0;
    for (byte value : data) {
      buffer = (buffer << 8) | (value & 0xff);
      bits += 8;
      while (bits >= 5) {
        out.append(BASE32.charAt((buffer >> (bits - 5)) & 0x1f));
        bits -= 5;
      }
    }
    if (bits > 0) {
      out.append(BASE32.charAt((buffer << (5 - bits)) & 0x1f));
    }
    return out.toString();
  }

  static byte[] base32Decode(String encoded) {
    String clean = encoded.replace("=", "").toUpperCase(Locale.ROOT);
    ByteBuffer out = ByteBuffer.allocate(clean.length() * 5 / 8);
    int buffer = 0;
    int bits = 0;
    for (char character : clean.toCharArray()) {
      int value = BASE32.indexOf(character);
      if (value < 0) {
        throw new IllegalArgumentException("Invalid base32 secret");
      }
      buffer = (buffer << 5) | value;
      bits += 5;
      if (bits >= 8) {
        out.put((byte) (buffer >> (bits - 8)));
        bits -= 8;
      }
    }
    return out.array();
  }

  // URLEncoder codifica el espacio como "+", que en una URI otpauth no es un espacio.
  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
