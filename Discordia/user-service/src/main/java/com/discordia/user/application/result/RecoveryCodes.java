package com.discordia.user.application.result;

import java.util.List;

/** Códigos de recuperación en claro: se entregan una sola vez y solo se guarda su hash. */
public record RecoveryCodes(List<String> codes) {
  public RecoveryCodes {
    codes = List.copyOf(codes);
  }

  @Override
  public String toString() {
    return "RecoveryCodes[count=" + codes.size() + "]";
  }
}
