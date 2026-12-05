package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.DeletionProgress;

public record DeletionResult(DeletionProgress progress) {
  public static final DeletionResult COMPLETED = new DeletionResult(DeletionProgress.COMPLETED);
  public static final DeletionResult RETRY = new DeletionResult(DeletionProgress.RETRY);
  public static final DeletionResult STALE = new DeletionResult(DeletionProgress.STALE);

  public DeletionResult {
    if (progress == null) throw new InvalidOperationResult();
  }
}
