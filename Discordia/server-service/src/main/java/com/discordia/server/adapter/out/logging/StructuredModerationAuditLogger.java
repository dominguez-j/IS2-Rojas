package com.discordia.server.adapter.out.logging;

import com.discordia.server.adapter.out.integration.LokiAuditPushClient;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Escribe la acción de moderación en el log estructurado que Loki indexa. Si hay una transacción
 * activa, el registro se difiere hasta que haga commit: así una acción que termina en rollback no
 * queda en el registro de auditoría.
 */
@Component
public class StructuredModerationAuditLogger implements ModerationAuditLoggerPort {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(StructuredModerationAuditLogger.class);

  /** Envío directo a Loki donde no hay Alloy (Azure); nulo en los tests que solo miran el log. */
  private final LokiAuditPushClient loki;

  @Autowired
  public StructuredModerationAuditLogger(LokiAuditPushClient loki) {
    this.loki = loki;
  }

  StructuredModerationAuditLogger() {
    this(null);
  }

  @Override
  public void log(ModerationAuditEntry entry) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              write(entry);
            }
          });
      return;
    }
    write(entry);
  }

  private void write(ModerationAuditEntry entry) {
    Map<String, Object> fields = fields(entry);
    LoggingEventBuilder event = LOGGER.atInfo().setMessage("Moderation action");
    fields.forEach(event::addKeyValue);
    event.log();
    if (loki != null) {
      loki.push(fields);
    }
  }

  /** Los mismos campos van al log y a Loki: la consulta los lee por estos nombres. */
  static Map<String, Object> fields(ModerationAuditEntry entry) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("event", "moderation_action");
    fields.put("server_id", entry.serverId());
    fields.put("actor", entry.actor());
    fields.put("action", entry.action().code());
    fields.put("target", entry.target());
    fields.put("target_username", entry.targetUsername());
    fields.put("role", entry.roleName());
    fields.put("reason", entry.reason());
    fields.put("report_id", entry.reportId());
    fields.put("report_status", entry.reportStatus());
    fields.put("actions_taken", entry.actionsTaken());
    fields.put("channel_id", entry.channelId());
    fields.put("category_id", entry.categoryId());
    fields.put("message_id", entry.messageId());
    fields.put("old_name", entry.oldName());
    fields.put("new_name", entry.newName());
    fields.put("old_description", entry.oldDescription());
    fields.put("new_description", entry.newDescription());
    fields.put("old_default_role_id", entry.oldDefaultRoleId());
    fields.put("new_default_role_id", entry.newDefaultRoleId());
    fields.put("words_count", entry.wordsCount());
    fields.put("created_at", entry.createdAt());
    return fields;
  }
}
