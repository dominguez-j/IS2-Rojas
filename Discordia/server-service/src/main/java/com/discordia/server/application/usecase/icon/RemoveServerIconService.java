package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.RemoveServerIconUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Quita el ícono del servidor. También cancela las cargas pendientes: si no, una que se apruebe
 * después volvería a poner un ícono que el propietario acaba de quitar. Sin ícono ni cargas no hace
 * nada, así que repetirlo es seguro.
 */
@Service
public class RemoveServerIconService implements RemoveServerIconUseCase {

  private final ServerIconOwnership ownership;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconFileCleanup fileCleanup;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public RemoveServerIconService(
      ServerIconOwnership ownership,
      ServerIconUploadRepositoryPort uploads,
      ServerIconFileCleanup fileCleanup,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.ownership = ownership;
    this.uploads = uploads;
    this.fileCleanup = fileCleanup;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public void execute(UUID serverId, String requesterUsername) {
    String actor = ownership.requireOwner(serverId, requesterUsername);

    uploads
        .findPendingByServerIdForUpdate(serverId)
        .forEach(
            pending ->
                fileCleanup.request(
                    uploads.save(pending.cancel()), ServerIconFileDeletion.CANCELLED));

    uploads
        .findCurrentByServerIdForUpdate(serverId)
        .ifPresent(
            current -> {
              fileCleanup.request(uploads.save(current.discard()), ServerIconFileDeletion.REMOVED);
              // Audit log: se quitó el ícono.
              audit.log(
                  ModerationAuditEntry.forServerIconAction(
                      serverId, actor, ModerationAction.SERVER_ICON_REMOVED, clock.instant()));
            });
  }
}
