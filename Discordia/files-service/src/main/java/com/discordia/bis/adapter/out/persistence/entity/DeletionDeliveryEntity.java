package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

/** Recibo durable de una solicitud de baja; event_id también es único. */
@Entity
@Table(name = "deletion_delivery")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DeletionDeliveryEntity {
  @EmbeddedId private DeletionDeliveryIdEntity id;

  @Column(name = "event_id", nullable = false, unique = true)
  private UUID eventId;

  @Column(name = "payload_hash", nullable = false, columnDefinition = "text")
  private String payloadHash;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "deletion_id", insertable = false, updatable = false)
  private DeletionRequestEntity deletion;
}
