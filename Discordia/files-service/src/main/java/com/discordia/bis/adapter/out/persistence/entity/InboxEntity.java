package com.discordia.bis.adapter.out.persistence.entity;

import com.discordia.bis.application.model.valueObject.InboxState;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Mapeo de inbox; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(name = "inbox")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class InboxEntity {
  @Id
  @Column(name = "operation_key", nullable = false, columnDefinition = "text")
  private String operationKey;

  @Column(name = "event_id", nullable = false, columnDefinition = "text")
  private String eventId;

  @Column(name = "payload_hash", nullable = false, columnDefinition = "text")
  private String payloadHash;

  @Enumerated(EnumType.STRING)
  @Column(name = "state", nullable = false, columnDefinition = "text")
  private InboxState state;

  @Column(name = "technical_failures", nullable = false)
  private int technicalFailures;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "result", nullable = true)
  private String result;

  @Column(name = "recorded_at", nullable = false)
  private Instant recordedAt;

  @Column(name = "next_attempt_at", nullable = true)
  private Instant nextAttemptAt;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (recordedAt != null) recordedAt = recordedAt.truncatedTo(ChronoUnit.MICROS);
    if (nextAttemptAt != null) nextAttemptAt = nextAttemptAt.truncatedTo(ChronoUnit.MICROS);
  }
}
