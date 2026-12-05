package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ModerationAuditEntry;
import java.util.List;
import java.util.UUID;

public interface ModerationAuditQueryPort {

  /**
   * Devuelve hasta {@code limit} entradas del servidor ordenadas por {@code entryId} descendente.
   * Con {@code before} no nulo, solo las de {@code entryId} menor a ese cursor.
   */
  List<ModerationAuditEntry> findByServerId(UUID serverId, Long before, int limit);
}
