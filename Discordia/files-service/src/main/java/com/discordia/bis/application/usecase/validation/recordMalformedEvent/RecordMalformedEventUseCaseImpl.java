package com.discordia.bis.application.usecase.validation.recordMalformedEvent;

import com.discordia.bis.application.command.validation.recordMalformedEvent.RecordMalformedEvent;
import com.discordia.bis.application.command.validation.recordMalformedEvent.RecordMalformedEventHandler;
import com.discordia.bis.application.port.out.TransactionManager;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Registra una entrega Pub/Sub malformada como terminal antes de su ACK. */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class RecordMalformedEventUseCaseImpl implements RecordMalformedEventUseCase {
  private final RecordMalformedEventHandler recordMalformedEventHandler;
  private final TransactionManager transactions;

  @Override
  public void handle(String pubSubMessageId, String payloadFingerprint) {
    transactions.mutate(
        () ->
            recordMalformedEventHandler.handle(
                new RecordMalformedEvent(pubSubMessageId, payloadFingerprint)));
  }
}
