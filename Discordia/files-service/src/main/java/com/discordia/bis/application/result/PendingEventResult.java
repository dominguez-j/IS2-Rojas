package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import java.util.Optional;

public record PendingEventResult(Optional<PendingEvent> event) {
  public PendingEventResult {
    if (event == null) throw new InvalidOperationResult();
  }
}
