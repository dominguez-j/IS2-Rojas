package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.ExpireServerIconUploadsUseCase;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * Vence los intentos cuyo archivo no llegó. Espera un margen después de que venció la URL de carga:
 * una subida que terminó en el último segundo todavía tiene que pasar por la validación. Además
 * pide borrar el archivo, por si la subida terminó tarde.
 */
@Service
public class ExpireServerIconUploadsService implements ExpireServerIconUploadsUseCase {

  static final Duration VALIDATION_GRACE = Duration.ofHours(1);
  static final int BATCH_SIZE = 100;

  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconFileCleanup fileCleanup;
  private final Clock clock;

  public ExpireServerIconUploadsService(
      ServerIconUploadRepositoryPort uploads, ServerIconFileCleanup fileCleanup, Clock clock) {
    this.uploads = uploads;
    this.fileCleanup = fileCleanup;
    this.clock = clock;
  }

  @Override
  public int execute() {
    var expired =
        uploads.findPendingExpiringBefore(clock.instant().minus(VALIDATION_GRACE), BATCH_SIZE);
    expired.forEach(
        upload ->
            fileCleanup.request(uploads.save(upload.expire()), ServerIconFileDeletion.EXPIRED));
    return expired.size();
  }
}
