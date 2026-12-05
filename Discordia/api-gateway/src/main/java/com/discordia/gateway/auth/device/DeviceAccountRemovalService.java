package com.discordia.gateway.auth.device;

import com.discordia.gateway.auth.SessionRevocationPublisher;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
@ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
class DeviceAccountRemovalService {

  private static final Logger log = LoggerFactory.getLogger(DeviceAccountRemovalService.class);
  private static final int BATCH_SIZE = 20;
  private static final int CONCURRENCY = 4;
  private static final Duration PUBLICATION_LEASE = Duration.ofMinutes(1);

  private final DeviceAccountsRepository accounts;
  private final LinkedDeviceSessions sessions;
  private final SessionRevocationPublisher publisher;
  private final Duration timeout;
  private final Duration retention;

  DeviceAccountRemovalService(
      DeviceAccountsRepository accounts,
      LinkedDeviceSessions sessions,
      SessionRevocationPublisher publisher,
      @Value("${DEVICE_ACCOUNTS_IO_TIMEOUT:PT2S}") Duration timeout,
      @Value("${DEVICE_ACCOUNTS_EXPIRED_RETENTION:P1D}") Duration retention) {
    if (retention.isNegative() || retention.getNano() != 0) {
      throw new IllegalArgumentException(
          "DEVICE_ACCOUNTS_EXPIRED_RETENTION must be a nonnegative number of seconds");
    }
    this.accounts = accounts;
    this.sessions = sessions;
    this.publisher = publisher;
    this.timeout = timeout;
    this.retention = retention;
  }

  Mono<Void> remove(UUID installation, String username) {
    DeviceAccountSessionService.validateUsername(username);
    return bounded(accounts.beginRemoval(installation, username)).flatMap(this::reconcile);
  }

  Mono<Void> reconcile(DeviceAccountsRepository.Removal removal) {
    // Retries use the captured sid. A replacement session belongs to another generation.
    return bounded(sessions.revoke(removal.username(), removal.sid()))
        .then(Mono.defer(() -> bounded(accounts.completeRemoval(removal, PUBLICATION_LEASE))))
        .flatMap(this::dispatch);
  }

  private Mono<Void> dispatch(DeviceAccountsRepository.Revocation event) {
    return Mono.defer(
            () -> publisher.publishRecorded(event.eventId(), event.sid(), event.occurredAt()))
        .onErrorResume(error -> retryLater("publication", error));
  }

  @Scheduled(
      cron = "${DEVICE_ACCOUNTS_MAINTENANCE_CRON:0 0 9,21 * * *}",
      zone = "America/Argentina/Buenos_Aires")
  Mono<Void> runBatch() {
    return Mono.defer(
        () -> {
          Instant cutoff = Instant.now();
          return bounded(accounts.beginExpiredRemovals(BATCH_SIZE))
              .then(bounded(accounts.pendingRemovals(BATCH_SIZE).collectList()))
              .flatMapMany(Flux::fromIterable)
              .flatMap(
                  removal ->
                      reconcile(removal).onErrorResume(error -> retryLater("removal", error)),
                  CONCURRENCY)
              .then(Mono.defer(() -> recoverPublications(cutoff)))
              .then(Mono.defer(() -> bounded(accounts.purgeExpired(retention, BATCH_SIZE))));
        });
  }

  private Mono<Void> recoverPublications(Instant cutoff) {
    return bounded(accounts.claimRevocations(BATCH_SIZE, PUBLICATION_LEASE, cutoff).collectList())
        .flatMap(
            events ->
                Flux.fromIterable(events)
                    .flatMap(this::dispatch, CONCURRENCY)
                    .then(
                        Mono.defer(
                            () ->
                                events.size() == BATCH_SIZE
                                    ? recoverPublications(cutoff)
                                    : Mono.empty())));
  }

  private Mono<Void> retryLater(String operation, Throwable error) {
    log.warn("Device account {} remains pending ({})", operation, error.getClass().getSimpleName());
    return Mono.empty();
  }

  private <T> Mono<T> bounded(Mono<T> operation) {
    return operation
        .timeout(timeout)
        .onErrorMap(
            error -> error instanceof DataAccessException || error instanceof TimeoutException,
            error -> DeviceAccountException.Reason.DEVICE_AUTH_UNAVAILABLE.failure());
  }
}
