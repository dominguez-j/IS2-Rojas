package com.discordia.bis.adapter.out.persistence.entity;

import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.WorkerTaskState;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Mapeo de worker_task; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(name = "worker_task")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class WorkerTaskEntity {
  @Id
  @Column(name = "task_id", nullable = false)
  private UUID taskId;

  @Column(name = "task_key", nullable = false, unique = true, columnDefinition = "text")
  private String taskKey;

  @Enumerated(EnumType.STRING)
  @Column(name = "kind", nullable = false, columnDefinition = "text")
  private TaskKind kind;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", nullable = false)
  private String payload;

  @Column(name = "scheduled_at", nullable = false)
  private Instant scheduledAt;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "state", nullable = false, columnDefinition = "text")
  private WorkerTaskState state;

  @Column(name = "technical_failures", nullable = false)
  private int technicalFailures;

  @Column(name = "last_failure_at", nullable = true)
  private Instant lastFailureAt;

  @Column(name = "lease_token", nullable = true)
  private UUID leaseToken;

  @Column(name = "lease_owner", nullable = true, columnDefinition = "text")
  private String leaseOwner;

  @Column(name = "lease_until", nullable = true)
  private Instant leaseUntil;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (scheduledAt != null) scheduledAt = scheduledAt.truncatedTo(ChronoUnit.MICROS);
    if (nextAttemptAt != null) nextAttemptAt = nextAttemptAt.truncatedTo(ChronoUnit.MICROS);
    if (lastFailureAt != null) lastFailureAt = lastFailureAt.truncatedTo(ChronoUnit.MICROS);
    if (leaseUntil != null) leaseUntil = leaseUntil.truncatedTo(ChronoUnit.MICROS);
    if (createdAt != null) createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
  }
}
