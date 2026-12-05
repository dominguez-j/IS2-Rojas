package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.ValidationProgress;

public record ValidationResult(ValidationProgress progress) {
  public ValidationResult {
    if (progress == null) throw new InvalidOperationResult();
  }

  public boolean isTerminal() {
    return progress == ValidationProgress.TERMINAL;
  }
}
