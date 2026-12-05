package com.discordia.user.domain.exception;

/** La operación sensible necesita el código del segundo factor y no vino en el pedido. */
public class TwoFactorCodeRequiredException extends RuntimeException {
  public TwoFactorCodeRequiredException() {
    super("two_factor_code_required");
  }
}
