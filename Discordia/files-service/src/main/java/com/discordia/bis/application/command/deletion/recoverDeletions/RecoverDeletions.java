package com.discordia.bis.application.command.deletion.recoverDeletions;

import com.discordia.bis.application.exception.InvalidTaskParameters;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Selecciona una carga conocida o un lote de obligaciones al corte de recuperación. */
public record RecoverDeletions(int limit, Optional<UUID> uploadId, Optional<Instant> cutoff) {
  public RecoverDeletions {
    if (limit < 1 || limit > 1000 || uploadId == null || cutoff == null)
      throw new InvalidTaskParameters();
  }
}
