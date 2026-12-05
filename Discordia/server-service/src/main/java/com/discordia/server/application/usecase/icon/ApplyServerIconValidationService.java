package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;
import com.discordia.server.application.port.in.icon.ApplyServerIconValidationUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconUpload;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Aplica el resultado del servicio de imágenes. Solo un intento pendiente cambia de estado: un
 * reenvío, o un resultado que llega después de que el intento venció o se canceló, no tiene efecto.
 *
 * <p>Un aprobado pasa a ser el ícono vigente salvo que ya haya uno más nuevo: si dos cargas se
 * aprueban fuera de orden, gana la última que se pidió y la otra se descarta. El ícono que deja de
 * estar vigente se descarta y se pide borrar sus archivos.
 */
@Service
public class ApplyServerIconValidationService implements ApplyServerIconValidationUseCase {

  private final ServerIconOwnership ownership;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconFileCleanup fileCleanup;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public ApplyServerIconValidationService(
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
  public void execute(ApplyServerIconValidationCommand command) {
    uploads
        .findByIdForUpdate(command.uploadId())
        .filter(ServerIconUpload::isPending)
        .ifPresent(upload -> apply(upload, command));
  }

  private void apply(ServerIconUpload upload, ApplyServerIconValidationCommand command) {
    if (!command.approved()) {
      // El archivo rechazado queda en el bucket pendiente: se pide borrarlo.
      fileCleanup.request(
          uploads.save(upload.reject(command.reason())), ServerIconFileDeletion.REJECTED);
      return;
    }

    // Ordena las aprobaciones del mismo servidor, para que no queden dos íconos vigentes.
    ownership.lock(upload.serverId());
    var current = uploads.findCurrentByServerIdForUpdate(upload.serverId());
    if (current.isPresent() && !upload.isNewerThan(current.get())) {
      fileCleanup.request(
          uploads.save(
              upload.approveOutdated(
                  command.validatedObject(), command.contentType(), command.sizeBytes())),
          ServerIconFileDeletion.OUTDATED);
      return;
    }

    current.ifPresent(
        previous ->
            fileCleanup.request(uploads.save(previous.discard()), ServerIconFileDeletion.REPLACED));
    var approved =
        uploads.save(
            upload.approveAndSelect(
                command.validatedObject(), command.contentType(), command.sizeBytes()));

    // Audit log: el ícono cambia recién al aprobarse, a nombre de quien lo subió.
    audit.log(
        ModerationAuditEntry.forServerIconAction(
            approved.serverId(),
            approved.createdBy(),
            ModerationAction.SERVER_ICON_UPDATED,
            clock.instant()));
  }
}
