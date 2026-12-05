package com.discordia.bis.adapter.out.persistence.entity;

import com.discordia.bis.application.model.valueObject.OutboxState;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Mapeo de outbox; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(name = "outbox")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class OutboxEntity {
  /** Completa ambos campos antes de que otra consulta pueda disparar un flush. */
  public void markSent(Instant at) {
    state = OutboxState.SENT;
    sentAt = at.truncatedTo(ChronoUnit.MICROS);
  }

  public void reopen() {
    state = OutboxState.PENDING;
    sentAt = null;
  }

  @Id
  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(name = "result_key", nullable = false, unique = true, columnDefinition = "text")
  private String resultKey;

  @Column(name = "event_type", nullable = false, columnDefinition = "text")
  private String eventType;

  @Column(name = "exchange_name", nullable = false, columnDefinition = "text")
  private String exchangeName;

  @Column(name = "routing_key", nullable = false, columnDefinition = "text")
  private String routingKey;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", nullable = false)
  private String payload;

  @Enumerated(EnumType.STRING)
  @Column(name = "state", nullable = false, columnDefinition = "text")
  private OutboxState state;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "sent_at", nullable = true)
  private Instant sentAt;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (createdAt != null) createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
    if (sentAt != null) sentAt = sentAt.truncatedTo(ChronoUnit.MICROS);
  }
}
