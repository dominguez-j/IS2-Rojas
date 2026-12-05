package com.discordia.server.adapter.out.persistence.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "outbox_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OutboxEventEntity {
  @Id
  @Column(name = "event_id")
  private UUID eventId;

  @Column(name = "event_type", nullable = false, length = 80)
  private String eventType;

  @Column(name = "routing_key", nullable = false, length = 120)
  private String routingKey;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String payload;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "last_error", length = 500)
  private String lastError;

  @Column(name = "exchange_name", length = 120)
  private String exchangeName;

  public OutboxEventEntity(
      UUID eventId,
      String eventType,
      String routingKey,
      String payload,
      Instant createdAt,
      Instant publishedAt,
      int attempts,
      String lastError) {
    this(
        eventId, eventType, routingKey, payload, createdAt, publishedAt, attempts, lastError, null);
  }
}
