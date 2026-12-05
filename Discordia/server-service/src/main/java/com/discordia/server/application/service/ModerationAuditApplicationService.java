package com.discordia.server.application.service;

import com.discordia.server.application.command.moderation.GetAuditLogCommand;
import com.discordia.server.application.port.in.moderation.GetAuditLogUseCase;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ModerationAuditApplicationService {

  private final GetAuditLogUseCase getAuditLogUseCase;

  public ModerationAuditApplicationService(GetAuditLogUseCase getAuditLogUseCase) {
    this.getAuditLogUseCase = getAuditLogUseCase;
  }

  /**
   * Sin {@code @Transactional} a propósito: la consulta a Loki puede tardar varios segundos y una
   * transacción abierta retendría una conexión del pool todo ese tiempo. La verificación de
   * permisos son lecturas sueltas que no necesitan una transacción común.
   */
  public List<ModerationAuditEntry> list(
      UUID serverId, Long before, int limit, String requesterUsername) {
    return getAuditLogUseCase.execute(
        new GetAuditLogCommand(serverId, before, limit), requesterUsername);
  }
}
