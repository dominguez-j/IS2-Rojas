package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.command.icon.ApplyServerIconThumbnailCommand;
import com.discordia.server.application.port.in.icon.ApplyServerIconThumbnailUseCase;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ServerIconStatus;
import org.springframework.stereotype.Service;

/**
 * Registra la miniatura de un ícono aprobado. Solo llega para archivos aprobados; si el intento ya
 * se descartó igual se registra, porque la baja de sus archivos sigue en curso. Un resultado
 * repetido, o uno de un intento que ya no existe, no tiene efecto.
 */
@Service
public class ApplyServerIconThumbnailService implements ApplyServerIconThumbnailUseCase {

  private final ServerIconUploadRepositoryPort uploads;

  public ApplyServerIconThumbnailService(ServerIconUploadRepositoryPort uploads) {
    this.uploads = uploads;
  }

  @Override
  public void execute(ApplyServerIconThumbnailCommand command) {
    uploads
        .findByIdForUpdate(command.uploadId())
        .filter(
            upload ->
                upload.status() == ServerIconStatus.APPROVED
                    || upload.status() == ServerIconStatus.DISCARDED)
        .ifPresent(
            upload ->
                uploads.save(upload.withThumbnail(command.available(), command.thumbnailObject())));
  }
}
