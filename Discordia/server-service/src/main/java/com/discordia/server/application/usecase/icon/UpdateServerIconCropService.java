package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.port.in.icon.UpdateServerIconCropUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Cambia el recorte del ícono vigente sin volver a subir el archivo. Exige el {@code uploadId} del
 * ícono que el cliente está viendo: si mientras tanto se aprobó otro, el recorte no le corresponde
 * y se responde que ese ícono ya no está.
 */
@Service
public class UpdateServerIconCropService implements UpdateServerIconCropUseCase {

  private final ServerIconOwnership ownership;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconViews views;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public UpdateServerIconCropService(
      ServerIconOwnership ownership,
      ServerIconUploadRepositoryPort uploads,
      ServerIconViews views,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.ownership = ownership;
    this.uploads = uploads;
    this.views = views;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public ServerIconView execute(UpdateServerIconCropCommand command) {
    String actor = ownership.requireOwner(command.serverId(), command.requesterUsername());
    var current =
        uploads
            .findCurrentByServerIdForUpdate(command.serverId())
            .filter(icon -> icon.uploadId().equals(command.uploadId()))
            .orElseThrow(
                () -> new ServerIconNotFoundException("The server icon is no longer current"));

    var updated = uploads.save(current.withCrop(command.crop()));
    // Audit log: cambió cómo se muestra el ícono.
    audit.log(
        ModerationAuditEntry.forServerIconAction(
            command.serverId(), actor, ModerationAction.SERVER_ICON_UPDATED, clock.instant()));
    return views.full(updated);
  }
}
