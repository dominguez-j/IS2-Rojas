package com.discordia.server.application.usecase.moderation;

import com.discordia.server.application.command.moderation.GetAuditLogCommand;
import com.discordia.server.application.port.in.moderation.GetAuditLogUseCase;
import com.discordia.server.application.port.out.ModerationAuditQueryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class GetAuditLogService implements GetAuditLogUseCase {

  private final ModerationAuditQueryPort audit;
  private final ServerPermissionVerifier permissionVerifier;

  public GetAuditLogService(
      ModerationAuditQueryPort audit, ServerPermissionVerifier permissionVerifier) {
    this.audit = audit;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public List<ModerationAuditEntry> execute(GetAuditLogCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.VIEW_AUDIT_LOG);
    return audit.findByServerId(command.serverId(), command.before(), command.limit());
  }
}
