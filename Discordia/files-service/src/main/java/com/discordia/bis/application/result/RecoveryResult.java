package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;

public record RecoveryResult(int count) {
  public RecoveryResult {
    if (count < 0) throw new InvalidOperationResult();
  }
}
