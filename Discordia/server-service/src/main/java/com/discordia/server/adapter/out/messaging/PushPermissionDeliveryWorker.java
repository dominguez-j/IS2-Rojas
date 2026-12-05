package com.discordia.server.adapter.out.messaging;

import com.discordia.server.adapter.messaging.contract.PushPermissionsContract;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushGenerationJobs;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushPermissionDelivery;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushPermissionDelivery.Dispatch;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushPermissionRecovery;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushPermissionRecovery.Claim;
import com.discordia.server.application.event.PushPermissionsPending;
import com.discordia.server.application.service.PushPermissionGenerationWindow;
import com.discordia.server.application.service.PushPermissionRetry;
import com.discordia.server.configuration.ServerEventsProperties;
import com.discordia.server.configuration.ServerMembershipProperties;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PushPermissionDeliveryWorker {
  private final PostgresPushPermissionDelivery delivery;
  private final RabbitTemplate rabbit;
  private final ServerEventsProperties events;
  private final Clock clock;
  private final PostgresPushGenerationJobs generationJobs;
  private final PostgresPushPermissionRecovery recovery;
  private final ObjectMapper json;
  private final OutboxEventRepository outbox;
  private final ServerMembershipProperties membership;
  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
  private ScheduledFuture<?> scheduled;
  private Instant deadline;
  private ScheduledFuture<?> recoveryRetry;
  private int recoveryDelay = 2;

  @EventListener(ApplicationReadyEvent.class)
  public void onReady() {
    scheduleGenerationWindow();
    wake();
    recoverWindow();
  }

  @Scheduled(cron = "0 0 3 * * *", zone = PushPermissionGenerationWindow.ZONE)
  public void scheduleGenerationWindow() {
    generationJobs.scheduleWindow();
  }

  @Scheduled(cron = "0 0 0,12 * * *", zone = "UTC")
  public void recoverWindow() {
    executor.execute(this::recover);
  }

  private void recover() {
    try {
      var window = recovery.claim();
      if (window.isPresent()) {
        recoverBatch(window.orElseThrow());
      } else if (recovery.busy()) {
        retryRecovery();
      } else {
        recoveryDelay = 2;
      }
    } catch (RuntimeException failure) {
      recoveryFailed(failure);
    }
  }

  private void recoverBatch(Claim window) {
    try {
      if (!recovery.renew(window)) {
        retryRecovery();
        return;
      }
      boolean full =
          dispatchBatch(
              () -> generationJobs.claim(window.cutoff()),
              () -> delivery.claim(window.cutoff()),
              5,
              5);
      if (full) {
        executor.execute(() -> recoverBatch(window));
      } else {
        recovery.complete(window);
        log.info("push.permissions.recovery_dispatched cutoff={}", window.cutoff());
        recoveryDelay = 2;
        wake();
      }
    } catch (RuntimeException failure) {
      recoveryFailed(failure);
    }
  }

  private void recoveryFailed(RuntimeException failure) {
    log.warn("push.permissions.recovery_failed errorType={}", failure.getClass().getSimpleName());
    retryRecovery();
  }

  private void retryRecovery() {
    if (executor.isShutdown() || recoveryRetry != null) return;
    recoveryRetry =
        executor.schedule(
            () -> {
              recoveryRetry = null;
              recover();
            },
            recoveryDelay,
            TimeUnit.MINUTES);
    recoveryDelay = Math.min(recoveryDelay * 2, 10);
  }

  @TransactionalEventListener
  public void afterCommit(PushPermissionsPending event) {
    if (event == PushPermissionsPending.INSTANCE) wake();
  }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void enqueueSyncWake(PushPermissionsPending event) {
    if (event != PushPermissionsPending.SYNC_REQUESTED) return;
    var id = UUID.randomUUID();
    var signal =
        new OutboxEventEntity(
            id,
            "PushPermissionsWake.v2",
            PushPermissionsContract.INTERNAL_WAKE,
            json.writeValueAsString(Map.of("eventId", id)),
            clock.instant(),
            null,
            0,
            null);
    signal.setExchangeName(membership.requestsExchange());
    outbox.save(signal);
  }

  public void wake() {
    schedule(clock.instant());
  }

  private synchronized void schedule(Instant due) {
    if (executor.isShutdown() || (deadline != null && !due.isBefore(deadline))) return;
    if (scheduled != null) scheduled.cancel(false);
    deadline = due;
    long delay = Math.max(0, Duration.between(clock.instant(), due).toMillis());
    scheduled = executor.schedule(this::drain, delay, TimeUnit.MILLISECONDS);
  }

  private void drain() {
    synchronized (this) {
      deadline = null;
      scheduled = null;
    }
    try {
      dispatchBatch(generationJobs::claim, delivery::claim, 25, 50);
      delivery
          .exhaustDue()
          .forEach(id -> log.warn("push.permissions.delivery_exhausted eventId={}", id));
      delivery.nextDue().ifPresent(this::schedule);
      generationJobs.nextDue().ifPresent(this::schedule);
    } catch (RuntimeException failure) {
      log.warn("push.permissions.delivery_failed errorType={}", failure.getClass().getSimpleName());
      schedule(clock.instant().plusSeconds(60));
    }
  }

  private boolean dispatchBatch(
      Supplier<Optional<PostgresPushGenerationJobs.Dispatch>> generation,
      Supplier<Optional<Dispatch>> obligation,
      int generationLimit,
      int obligationLimit) {
    int generations = 0;
    while (generations < generationLimit) {
      var work = generation.get();
      if (work.isEmpty()) break;
      publishGeneration(work.orElseThrow());
      generations++;
    }
    int obligations = 0;
    while (obligations < obligationLimit) {
      var work = obligation.get();
      if (work.isEmpty()) break;
      publish(work.orElseThrow());
      obligations++;
    }
    return generations == generationLimit || obligations == obligationLimit;
  }

  private void publish(Dispatch dispatch) {
    String error =
        publishConfirmed(
            dispatch.eventId(),
            events.exchange(),
            PushPermissionsContract.AUTHORIZATION_CHANGED,
            dispatch.json());
    delivery.release(dispatch, error);
    int minutes = PushPermissionRetry.delayMinutes(dispatch.attempt());
    UUID signal = UUID.randomUUID();
    String wakeError =
        publishConfirmed(
            signal,
            membership.requestsExchange(),
            PushPermissionsContract.retryKey(minutes),
            json.writeValueAsString(Map.of("eventId", dispatch.eventId())));
    if (wakeError != null)
      log.warn("push.permissions.retry_signal_failed eventId={}", dispatch.eventId());
  }

  private void publishGeneration(PostgresPushGenerationJobs.Dispatch dispatch) {
    String type = PushPermissionsContract.GENERATION_PREFIX + dispatch.phase();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("eventId", dispatch.request());
    body.put("type", type);
    body.put("source", "server");
    body.put("version", 2);
    if (!"query".equals(dispatch.phase())) body.put("operationKey", dispatch.key());
    if (dispatch.generation() != null) body.put("generation", dispatch.generation());
    String error =
        publishConfirmed(
            dispatch.request(), events.exchange(), type + ".v2", json.writeValueAsString(body));
    if (error != null) log.warn("push.permissions.generation_dispatch_failed reason={}", error);
    generationJobs.release(dispatch);
  }

  private String publishConfirmed(UUID id, String exchange, String key, String body) {
    CorrelationData correlation = new CorrelationData(id.toString());
    try {
      rabbit.convertAndSend(
          exchange,
          key,
          body,
          message -> {
            message.getMessageProperties().setContentType("application/json");
            message
                .getMessageProperties()
                .setDeliveryMode(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
            message.getMessageProperties().setMessageId(id.toString());
            return message;
          },
          correlation);
      return correlation.getFuture().get(5, TimeUnit.SECONDS).ack()
              && correlation.getReturned() == null
          ? null
          : "UNCONFIRMED";
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      return "INTERRUPTED";
    } catch (Exception failure) {
      return failure.getClass().getSimpleName();
    }
  }

  @PreDestroy
  public synchronized void stop() {
    executor.shutdownNow();
  }
}
