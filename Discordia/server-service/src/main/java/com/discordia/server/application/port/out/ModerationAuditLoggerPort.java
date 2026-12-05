package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ModerationAuditEntry;

/** Emits structured moderation events to the application log. */
public interface ModerationAuditLoggerPort {

  void log(ModerationAuditEntry entry);
}
