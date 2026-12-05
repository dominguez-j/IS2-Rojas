package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.DeletionWork;
import java.util.Optional;

public record DeletionWorkResult(Optional<DeletionWork> work) {
  public DeletionWorkResult {
    if (work == null) throw new InvalidOperationResult();
  }
}
