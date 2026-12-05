package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.ValidationProgress;

public record ValidationFailureResult(
    ValidationProgress progress, boolean recorded, boolean exhausted) {
  public ValidationFailureResult {
    if (progress == null || (exhausted && (!recorded || progress != ValidationProgress.TERMINAL)))
      throw new InvalidOperationResult();
  }
}
