package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidPendingEvent;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public record PendingEvent(
    UUID id, String type, String exchange, String routingKey, String payload) {
  public PendingEvent {
    if (id == null) throw new InvalidPendingEvent();
    for (String field : new String[] {type, exchange, routingKey, payload}) {
      if (field == null || field.isBlank()) {
        throw new InvalidPendingEvent();
      }
    }
    if (payload.getBytes(StandardCharsets.UTF_8).length > 65536) {
      throw new InvalidPendingEvent();
    }
  }
}
