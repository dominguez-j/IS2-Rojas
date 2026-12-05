package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.WorkerTaskEntity;
import com.discordia.bis.adapter.out.persistence.mapper.TaskAdmissionEventFactory;
import com.discordia.bis.adapter.out.persistence.mapper.WorkerTaskEntityMapper;
import com.discordia.bis.adapter.shared.JsonUtilities;
import com.discordia.bis.adapter.shared.ObjectUtilities;
import com.discordia.bis.application.exception.InvalidTaskParameters;
import com.discordia.bis.application.exception.TaskIdentityConflict;
import com.discordia.bis.application.model.factory.taskClaim.TaskClaimFactory;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.RecoveryTaskTiming;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.WorkerTask;
import com.discordia.bis.application.model.valueObject.WorkerTaskState;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public final class TaskRepositoryAdapter implements TaskRepository, BrokerTaskDispatchRepository {
  private final TaskClaimFactory taskClaimFactory;
  private final WorkerTaskEntityMapper workerTaskEntityMapper;
  private final WorkerTaskJpaRepository workerTaskJpaRepository;
  private final WorkerDispatchRecoveryJpaRepository recoveryWindows;
  private final TimeProvider timeProvider;
  private final JsonUtilities jsonUtilities;
  private final TransactionManager transactionManager;
  private final ObjectUtilities objectUtilities;
  private final TaskAdmissionEventFactory taskAdmissionEvents;
  private final ApplicationEventPublisher events;

  @Override
  public Optional<WorkerTask> getByIdAndTokenIfOwned(UUID taskId, UUID token) {
    return this.workerTaskJpaRepository
        .getTaskByIdAndTokenIfOwned(taskId, token, this.timeProvider.now())
        .map(this.workerTaskEntityMapper::fromEntity);
  }

  @Override
  public Optional<WorkerTask> getById(UUID taskId) {
    return this.workerTaskJpaRepository
        .findById(taskId)
        .map(this.workerTaskEntityMapper::fromEntity);
  }

  public boolean enqueueTask(String key, TaskKind kind, String payload, Instant scheduledAt) {
    return enqueueTask(key, kind, payload, scheduledAt, 0, scheduledAt);
  }

  @Override
  public boolean enqueueTask(
      String key,
      TaskKind kind,
      String payload,
      Instant scheduledAt,
      int technicalFailures,
      Instant nextAttemptAt) {
    stringMustNotBeBlank(key);
    if (kind == null
        || payload == null
        || scheduledAt == null
        || nextAttemptAt == null
        || technicalFailures < 0
        || technicalFailures >= ConfigVault.TECHNICAL_ATTEMPT_LIMIT
        || nextAttemptAt.isBefore(scheduledAt)) throw new InvalidTaskParameters();
    var at = scheduledAt.truncatedTo(ChronoUnit.MICROS);
    return this.transactionManager.transact(
        () -> {
          var id = UUID.randomUUID();
          if (this.workerTaskJpaRepository.insertIfAbsent(
                  id,
                  key,
                  kind.name(),
                  payload,
                  at,
                  technicalFailures,
                  nextAttemptAt.truncatedTo(ChronoUnit.MICROS))
              == 1) {
            taskAdmissionEvents
                .create(
                    kind,
                    id,
                    () ->
                        workerTaskJpaRepository
                            .findDeletionDispatchFlow(id)
                            .map(BrokerTaskFlow::valueOf))
                .ifPresent(events::publishEvent);
            return true;
          }
          var previous =
              this.workerTaskJpaRepository
                  .findByTaskKey(key)
                  .orElseThrow(TaskIdentityConflict::new);
          if (previous.getKind() != kind
              || !previous.getScheduledAt().equals(at)
              || !this.jsonUtilities.match(previous.getPayload(), payload))
            throw new TaskIdentityConflict();
          return false;
        });
  }

  public List<TaskClaim> claimTasksWithKind(
      Set<TaskKind> kinds, int capacity, String owner, Duration lease) {
    return claim(kinds, null, null, null, capacity, owner, lease);
  }

  @Override
  public Optional<TaskClaim> claimBrokerTask(
      BrokerTaskFlow flow, UUID id, String owner, Duration lease) {
    return switch (flow) {
      case VALIDATE_IMAGE -> claimTask(id, TaskKind.VALIDATE_IMAGE, owner, lease);
      case GENERATE_THUMBNAIL -> claimTask(id, TaskKind.GENERATE_THUMBNAIL, owner, lease);
      case RECONCILE -> claimTask(id, TaskKind.RECONCILE, owner, lease);
      case AVATAR_DELETE, EMOJI_DELETE, SERVER_ICON_DELETE ->
          claim(Set.of(TaskKind.DELETE), Objects.requireNonNull(id), null, flow, 1, owner, lease)
              .stream()
              .findFirst();
    };
  }

  @Override
  public Optional<Duration> pendingDelay(BrokerTaskFlow flow, UUID id) {
    return workerTaskJpaRepository.brokerTaskDelay(flow.name(), id).map(Duration::ofMillis);
  }

  @Override
  public Optional<Instant> startBrokerTaskRecovery(BrokerTaskFlow flow) {
    return transactionManager.transact(() -> recoveryWindows.start(flow.name()));
  }

  @Override
  public List<RecoveryTaskTiming> brokerTaskRecoveryPage(
      BrokerTaskFlow flow, Instant cutoff, Optional<UUID> after) {
    return workerTaskJpaRepository
        .brokerTaskRecoveryPage(flow.name(), cutoff, after.orElse(null))
        .stream()
        .map(this::recoveryTiming)
        .toList();
  }

  @Override
  public void confirmBrokerTaskDispatch(UUID id) {
    transactionManager.transact(
        () -> {
          workerTaskJpaRepository.confirmBrokerTaskDispatch(id);
          return true;
        });
  }

  @Override
  public Optional<TaskClaim> claimTask(UUID id, TaskKind kind, String owner, Duration lease) {
    return claim(Set.of(kind), Objects.requireNonNull(id), null, null, 1, owner, lease).stream()
        .findFirst();
  }

  @Override
  public Optional<Instant> startDispatchRecovery(TaskKind kind) {
    return transactionManager.transact(() -> recoveryWindows.start(kind.name()));
  }

  @Override
  public Optional<TaskClaim> claimRecoveryTask(
      TaskKind kind, Instant cutoff, String owner, Duration lease) {
    return claim(Set.of(kind), null, Objects.requireNonNull(cutoff), null, 1, owner, lease).stream()
        .findFirst();
  }

  private List<TaskClaim> claim(
      Set<TaskKind> kinds,
      UUID id,
      Instant cutoff,
      BrokerTaskFlow flow,
      int capacity,
      String owner,
      Duration lease) {
    if (kinds == null || kinds.stream().anyMatch(Objects::isNull) || capacity < 1)
      throw new InvalidTaskParameters();
    this.stringMustNotBeBlank(owner);
    long millis = this.convertToPositiveMillis(lease);
    if (kinds.isEmpty()) return List.of();
    return this.transactionManager.transact(
        () ->
            this.workerTaskJpaRepository
                .claimTasksWithKind(
                    kinds.stream().map(Enum::name).collect(Collectors.toSet()),
                    id,
                    cutoff,
                    flow == null ? null : flow.name(),
                    capacity,
                    owner,
                    UUID.randomUUID(),
                    millis)
                .stream()
                .map(row -> toClaim(row, cutoff != null))
                .toList());
  }

  private TaskClaim toClaim(WorkerTaskJpaRepository.ClaimedTaskRow row, boolean recovery) {
    var kind = TaskKind.valueOf(row.getKind());
    if (recovery) {
      return new TaskClaim(
          row.getTaskId(),
          kind,
          row.getPayload(),
          row.getLeaseToken(),
          row.getLeaseUntil(),
          Optional.of(recoveryTiming(row)));
    }
    return taskClaimFactory.create(
        row.getTaskId(), kind, row.getPayload(), row.getLeaseToken(), row.getLeaseUntil());
  }

  private RecoveryTaskTiming recoveryTiming(WorkerTaskJpaRepository.RecoveryTaskRow row) {
    return new RecoveryTaskTiming(
        row.getTaskId(), row.getCreatedAt(), row.getEligibleAt(), row.getObservedAt());
  }

  /*
   * Actualiza transaccionalmente la tarea dentificada por el id, con el token, para marcarla como COMPLETED y limpiar
   * los detalles del token.
   * Devuelve si la tarea se pudo tomar o no (false si no existe la tarea o el token venció).
   * */
  public boolean markTaskCompleted(UUID id, UUID token) {
    return applyMutationWithToken(
        id,
        token,
        task -> {
          task.setState(WorkerTaskState.COMPLETED);
          release(task);
        });
  }

  public boolean extendTokenDurationForTask(UUID id, UUID token, Duration lease) {
    long millis = convertToPositiveMillis(lease);
    return applyMutationWithToken(
        id, token, task -> task.setLeaseUntil(this.timeProvider.now().plusMillis(millis)));
  }

  public boolean recordFailure(UUID id, UUID token) {
    return applyMutationWithToken(
        id,
        token,
        task -> {
          var now = this.timeProvider.now();
          boolean publication = task.getKind() == TaskKind.PUBLISH_OUTBOX;
          int previous = task.getTechnicalFailures();
          if (publication && previous == ConfigVault.TECHNICAL_ATTEMPT_LIMIT) previous = 0;
          task.setTechnicalFailures(previous + 1);
          task.setLastFailureAt(now);
          task.setNextAttemptAt(now.plusSeconds(10L << previous));
          task.setState(
              !publication && previous + 1 >= ConfigVault.TECHNICAL_ATTEMPT_LIMIT
                  ? WorkerTaskState.EXHAUSTED
                  : WorkerTaskState.READY);
          release(task);
        });
  }

  /*
   * Toma un id, token y transformación/mutación. Lanza InvalidTaskParameters si el id o el token son nulos.
   * Cuando son válidos, en una transacción lockea la tarea claimeada con el tiempo actual para revisar si el token
   * venció, la refresca, aplica la transformación, y flushea el repositorio para ver reflejado el cambio.
   * Si el lock devolvió vacío, devuelve false; si no, devuelve true.
   * */
  private boolean applyMutationWithToken(UUID id, UUID token, Consumer<WorkerTaskEntity> mutation) {
    if (id == null || token == null) throw new InvalidTaskParameters();
    return Boolean.TRUE.equals(
        this.transactionManager.transact(
            () ->
                this.workerTaskJpaRepository
                    .lockTaskByIdAndTokenAndTime(id, token, this.timeProvider.now())
                    .map(
                        task -> {
                          this.objectUtilities.refresh(task);
                          mutation.accept(task);
                          this.workerTaskJpaRepository.flush();
                          return true;
                        })
                    .orElse(false)));
  }

  /*
   * Limpia el token de una tarea y los datos asociados (dueño y tiempo de vida).
   * */
  private void release(WorkerTaskEntity task) {
    task.setLeaseToken(null);
    task.setLeaseOwner(null);
    task.setLeaseUntil(null);
  }

  private long convertToPositiveMillis(Duration lease) {
    if (lease == null || lease.toMillis() < 1) throw new InvalidTaskParameters();
    return lease.toMillis();
  }

  private void stringMustNotBeBlank(String value) {
    if (value == null || value.isBlank()) throw new InvalidTaskParameters();
  }
}
