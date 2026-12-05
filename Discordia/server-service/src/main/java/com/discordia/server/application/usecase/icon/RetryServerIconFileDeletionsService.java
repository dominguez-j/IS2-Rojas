package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.RetryServerIconFileDeletionsUseCase;
import com.discordia.server.application.port.out.ServerIconFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.ServerIconFileDeletionRequestPort;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/** Vuelve a pedir las bajas sin confirmar, con la misma espera que las de emojis. */
@Service
public class RetryServerIconFileDeletionsService implements RetryServerIconFileDeletionsUseCase {

  static final Duration CONFIRMATION_WAIT = Duration.ofMinutes(15);
  static final int BATCH_SIZE = 100;

  private final ServerIconFileDeletionRepositoryPort deletions;
  private final ServerIconFileDeletionRequestPort requests;
  private final Clock clock;

  public RetryServerIconFileDeletionsService(
      ServerIconFileDeletionRepositoryPort deletions,
      ServerIconFileDeletionRequestPort requests,
      Clock clock) {
    this.deletions = deletions;
    this.requests = requests;
    this.clock = clock;
  }

  @Override
  public int execute() {
    var now = clock.instant();
    var unconfirmed =
        deletions.findUnconfirmedRequestedBefore(now.minus(CONFIRMATION_WAIT), BATCH_SIZE);
    unconfirmed.forEach(deletion -> requests.request(deletions.save(deletion.retry(now))));
    return unconfirmed.size();
  }
}
