package com.discordia.server.adapter.out.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.server.adapter.out.integration.LokiAuditPushClient;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class StructuredModerationAuditLoggerTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000700");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000702");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldEmitAStructuredModerationEvent() {
    Logger logger = (Logger) LoggerFactory.getLogger(StructuredModerationAuditLogger.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);

    try {
      new StructuredModerationAuditLogger()
          .log(
              ModerationAuditEntry.forChannelAction(
                  SERVER_ID,
                  "mateo",
                  ModerationAction.CHANNEL_CREATED,
                  CHANNEL_ID,
                  "general",
                  NOW));
    } finally {
      logger.detachAppender(appender);
    }

    assertThat(appender.list).hasSize(1);
    ILoggingEvent event = appender.list.getFirst();
    assertThat(event.getFormattedMessage()).isEqualTo("Moderation action");

    Map<String, Object> values = new HashMap<>();
    event.getKeyValuePairs().forEach(pair -> values.put(pair.key, pair.value));
    assertThat(values)
        .containsEntry("event", "moderation_action")
        .containsEntry("server_id", SERVER_ID)
        .containsEntry("actor", "mateo")
        .containsEntry("action", "channel_created")
        .containsEntry("channel_id", CHANNEL_ID)
        .containsEntry("target", "general")
        .containsEntry("created_at", NOW);
  }

  @Test
  void shouldWriteOnlyAfterTheTransactionCommits() {
    ListAppender<ILoggingEvent> appender = attachAppender();
    TransactionSynchronizationManager.initSynchronization();
    try {
      new StructuredModerationAuditLogger().log(channelCreated());
      assertThat(appender.list).isEmpty();

      TransactionSynchronizationManager.getSynchronizations()
          .forEach(TransactionSynchronization::afterCommit);
      assertThat(appender.list).hasSize(1);
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
      detachAppender(appender);
    }
  }

  @Test
  void shouldNotWriteWhenTheTransactionRollsBack() {
    ListAppender<ILoggingEvent> appender = attachAppender();
    TransactionSynchronizationManager.initSynchronization();
    try {
      new StructuredModerationAuditLogger().log(channelCreated());

      TransactionSynchronizationManager.getSynchronizations()
          .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
      assertThat(appender.list).isEmpty();
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
      detachAppender(appender);
    }
  }

  @Test
  void forwardsTheSameFieldsToLokiWhenTheDirectPushIsConfigured() {
    var loki = org.mockito.Mockito.mock(LokiAuditPushClient.class);

    new StructuredModerationAuditLogger(loki).log(channelCreated());

    @SuppressWarnings("unchecked")
    var captor =
        (org.mockito.ArgumentCaptor<Map<String, Object>>)
            (org.mockito.ArgumentCaptor<?>) org.mockito.ArgumentCaptor.forClass(Map.class);
    org.mockito.Mockito.verify(loki).push(captor.capture());
    assertThat(captor.getValue())
        .containsEntry("event", "moderation_action")
        .containsEntry("server_id", SERVER_ID)
        .containsEntry("action", "channel_created")
        .containsEntry("created_at", NOW);
  }

  private static ModerationAuditEntry channelCreated() {
    return ModerationAuditEntry.forChannelAction(
        SERVER_ID, "mateo", ModerationAction.CHANNEL_CREATED, CHANNEL_ID, "general", NOW);
  }

  private static ListAppender<ILoggingEvent> attachAppender() {
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    ((Logger) LoggerFactory.getLogger(StructuredModerationAuditLogger.class)).addAppender(appender);
    return appender;
  }

  private static void detachAppender(ListAppender<ILoggingEvent> appender) {
    ((Logger) LoggerFactory.getLogger(StructuredModerationAuditLogger.class))
        .detachAppender(appender);
  }
}
