package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;
import com.discordia.server.application.port.in.icon.ConfirmServerIconFileDeletionUseCase;
import com.discordia.server.application.port.out.ServerIconFileDeletionRepositoryPort;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Registra que el servicio de imágenes terminó una baja. Es idempotente; una confirmación que no
 * corresponde a ninguna baja conocida, o que no coincide con su intento, se rechaza.
 */
@Service
public class ConfirmServerIconFileDeletionService implements ConfirmServerIconFileDeletionUseCase {

  private final ServerIconFileDeletionRepositoryPort deletions;
  private final Clock clock;

  public ConfirmServerIconFileDeletionService(
      ServerIconFileDeletionRepositoryPort deletions, Clock clock) {
    this.deletions = deletions;
    this.clock = clock;
  }

  @Override
  public void execute(ConfirmServerIconFileDeletionCommand command) {
    var deletion =
        deletions
            .findByIdForUpdate(command.deletionId())
            .filter(found -> found.uploadId().equals(command.uploadId()))
            .orElseThrow(() -> new IllegalArgumentException("Unknown server icon file deletion"));
    if (deletion.isCompleted()) return;
    deletions.save(deletion.complete(command.requestNo(), clock.instant()));
  }
}
