package com.discordia.user.application.usecase;

import com.discordia.user.application.command.RequestPasswordRecoveryCommand;
import com.discordia.user.application.port.in.RequestPasswordRecoveryUseCase;
import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.PasswordRecoveryRepositoryPort;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.PasswordRecovery;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Email;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RequestPasswordRecoveryService implements RequestPasswordRecoveryUseCase {
  private static final Duration MAXIMUM_TTL = Duration.ofHours(1);

  private final UserRepositoryPort users;
  private final PasswordRecoveryRepositoryPort recoveries;
  private final RecoveryTokenPort tokens;
  private final IntegrationEventPort events;
  private final Clock clock;
  private final Duration ttl;
  private final Duration rateLimitWindow;
  private final int maxRequestsPerWindow;

  public RequestPasswordRecoveryService(
      UserRepositoryPort users,
      PasswordRecoveryRepositoryPort recoveries,
      RecoveryTokenPort tokens,
      IntegrationEventPort events,
      Clock clock,
      @Value("${password-recovery.ttl}") Duration ttl,
      @Value("${password-recovery.rate-limit-window}") Duration rateLimitWindow,
      @Value("${password-recovery.max-requests-per-window}") int maxRequestsPerWindow) {
    if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(MAXIMUM_TTL) > 0) {
      throw new IllegalArgumentException(
          "password-recovery.ttl must be between 1 nanosecond and 1 hour");
    }
    this.users = users;
    this.recoveries = recoveries;
    this.tokens = tokens;
    this.events = events;
    this.clock = clock;
    this.ttl = ttl;
    this.rateLimitWindow = rateLimitWindow;
    this.maxRequestsPerWindow = maxRequestsPerWindow;
  }

  @Override
  @Transactional
  public void execute(RequestPasswordRecoveryCommand command) {
    String email = new Email(command.email()).value();
    User user =
        users.findByEmail(email).filter(candidate -> candidate.deletedAt() == null).orElse(null);
    if (user == null) {
      return;
    }

    Instant now = clock.instant();
    if (recoveries.countCreatedSince(user.username(), now.minus(rateLimitWindow))
        >= maxRequestsPerWindow) {
      return;
    }
    recoveries.invalidateActiveForUser(user.username(), now);
    String rawToken = tokens.generate();
    Instant expiresAt = now.plus(ttl);
    recoveries.save(
        new PasswordRecovery(
            UUID.randomUUID(), user.username(), tokens.hash(rawToken), now, expiresAt, null));
    events.enqueueRecoveryEmail(user.username(), user.email(), rawToken, expiresAt);
  }
}
