package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.port.in.icon.RequestServerIconUploadUseCase;
import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.result.icon.ServerIconUploadTicket;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Reserva un intento de ícono y firma la carga de su archivo. Permiso, tipo, tamaño y recorte se
 * validan antes de entregar la URL, así un rechazo nunca llega a subir nada. El ícono vigente no
 * cambia hasta que el servicio de imágenes aprueba el archivo.
 */
@Service
public class RequestServerIconUploadService implements RequestServerIconUploadUseCase {

  private final ServerIconOwnership ownership;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconImageStoragePort storage;
  private final Clock clock;

  public RequestServerIconUploadService(
      ServerIconOwnership ownership,
      ServerIconUploadRepositoryPort uploads,
      ServerIconImageStoragePort storage,
      Clock clock) {
    this.ownership = ownership;
    this.uploads = uploads;
    this.storage = storage;
    this.clock = clock;
  }

  @Override
  public ServerIconUploadTicket execute(RequestServerIconUploadCommand command) {
    String actor = ownership.requireOwner(command.serverId(), command.requesterUsername());
    var request = new ServerIconUploadRequest(command.contentType(), command.sizeBytes());

    UUID uploadId = UUID.randomUUID();
    var signed = storage.uploadUrl(uploadId, request);
    var upload =
        uploads.save(
            ServerIconUpload.pending(
                uploadId,
                command.serverId(),
                request,
                command.crop(),
                actor,
                clock.instant(),
                signed.expiresAt()));
    return new ServerIconUploadTicket(upload, signed);
  }
}
