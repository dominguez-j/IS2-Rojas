package com.discordia.bis.application.model.factory.pendingEvent;

import com.discordia.bis.application.model.valueObject.OutboxEntry;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import org.springframework.stereotype.Component;

@Component
public class PendingEventFactoryImpl implements PendingEventFactory {
  @Override
  public PendingEvent fromOutboxEntry(OutboxEntry outboxEntry) {
    return new PendingEvent(
        outboxEntry.eventId(),
        outboxEntry.eventType(),
        outboxEntry.exchangeName(),
        outboxEntry.routingKey(),
        outboxEntry.payload());
  }
}
