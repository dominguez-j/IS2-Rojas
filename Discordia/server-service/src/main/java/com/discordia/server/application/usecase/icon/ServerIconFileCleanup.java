package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.out.ServerIconFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.ServerIconFileDeletionRequestPort;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconUpload;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Registra la baja de los archivos de un intento de ícono y la pide al servicio de imágenes, dentro
 * de la transacción del cambio que la origina: si ese cambio se deshace, tampoco queda la baja. Hay
 * una sola por intento, así que pedirla dos veces no la duplica.
 */
@Service
public class ServerIconFileCleanup {

  private final ServerIconFileDeletionRepositoryPort deletions;
  private final ServerIconFileDeletionRequestPort requests;
  private final Clock clock;

  public ServerIconFileCleanup(
      ServerIconFileDeletionRepositoryPort deletions,
      ServerIconFileDeletionRequestPort requests,
      Clock clock) {
    this.deletions = deletions;
    this.requests = requests;
    this.clock = clock;
  }

  public void request(ServerIconUpload upload, String reason) {
    if (deletions.existsByUploadId(upload.uploadId())) return;
    requests.request(
        deletions.save(ServerIconFileDeletion.requested(upload, reason, clock.instant())));
  }
}
