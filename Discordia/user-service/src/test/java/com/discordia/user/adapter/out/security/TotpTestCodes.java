package com.discordia.user.adapter.out.security;

import java.time.Instant;

/** Calcula el código que mostraría una app autenticadora, para tests fuera de este paquete. */
public final class TotpTestCodes {
  private TotpTestCodes() {}

  public static String codeAt(String base32Secret, Instant instant) {
    long step = Math.floorDiv(instant.getEpochSecond(), TotpTwoFactorCodeAdapter.PERIOD_SECONDS);
    return TotpTwoFactorCodeAdapter.codeAt(
        TotpTwoFactorCodeAdapter.base32Decode(base32Secret), step);
  }
}
