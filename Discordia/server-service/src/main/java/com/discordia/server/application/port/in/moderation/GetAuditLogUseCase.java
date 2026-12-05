package com.discordia.server.application.port.in.moderation;

import com.discordia.server.application.command.moderation.GetAuditLogCommand;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.util.List;

public interface GetAuditLogUseCase {

  List<ModerationAuditEntry> execute(GetAuditLogCommand command, String requesterUsername);
}
