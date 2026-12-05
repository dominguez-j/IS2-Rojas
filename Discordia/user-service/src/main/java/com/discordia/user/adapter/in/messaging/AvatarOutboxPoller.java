package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.port.out.AvatarPublicationRepository;
import com.discordia.user.application.service.AvatarOutboxPublicationService;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Capacidad local acotada; las reservas PostgreSQL reparten trabajo entre instancias. */
@Component
public final class AvatarOutboxPoller {
  private static final Logger LOG = LoggerFactory.getLogger(AvatarOutboxPoller.class);
  private final AvatarPublicationRepository repository;
  private final AvatarOutboxPublicationService service;
  private final AvatarConfigVault config;
  private final Semaphore capacity;
  private final ExecutorService executor;
  private boolean closed;

  public AvatarOutboxPoller(
      AvatarPublicationRepository repository,
      AvatarOutboxPublicationService service,
      AvatarConfigVault config) {
    this.repository = repository;
    this.service = service;
    this.config = config;
    if (config.outboxConcurrency() < 1
        || config.outboxLease().compareTo(config.outboxConfirmTimeout().multipliedBy(2)) <= 0)
      throw new IllegalArgumentException("Invalid avatar publisher capacity or lease");
    capacity = new Semaphore(config.outboxConcurrency());
    executor = Executors.newFixedThreadPool(config.outboxConcurrency());
  }

  /** Reserva permisos antes de reclamar; no espera a que terminen las publicaciones. */
  @Scheduled(fixedDelayString = "#{@avatarConfigVault.outboxPollMs()}")
  public synchronized void poll() {
    if (closed || !config.outboxEnabled()) return;
    int reserved = 0, transferred = 0;
    while (capacity.tryAcquire()) reserved++;
    if (reserved == 0) return;
    try {
      var publications = repository.claim(reserved, config.outboxLease());
      if (publications.size() > reserved)
        throw new IllegalStateException("Claim exceeds local capacity");
      for (var publication : publications) {
        executor.execute(
            () -> {
              try {
                int failures = service.publish(publication);
                if (failures >= config.outboxAlertThreshold())
                  LOG.error(
                      "Avatar outbox publication remains pending; event_id={} failures={}",
                      publication.eventId(),
                      failures);
                else if (failures > 0)
                  LOG.warn(
                      "Avatar outbox publication scheduled for retry; event_id={}",
                      publication.eventId());
              } catch (RuntimeException failure) {
                LOG.warn(
                    "Avatar outbox publication could not be consolidated; event_id={}",
                    publication.eventId());
              } finally {
                capacity.release();
              }
            });
        transferred++;
      }
    } catch (RuntimeException failure) {
      LOG.warn("Avatar outbox claim or dispatch failed");
    } finally {
      capacity.release(reserved - transferred);
    }
  }

  /** Deja reservas no terminadas recuperables; no elimina mensajes durante el cierre. */
  @PreDestroy
  public void close() {
    synchronized (this) {
      closed = true;
      executor.shutdown();
    }
    try {
      if (!executor.awaitTermination(config.outboxShutdownWaitSeconds(), TimeUnit.SECONDS))
        executor.shutdownNow();
    } catch (InterruptedException interrupted) {
      executor.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }
}
