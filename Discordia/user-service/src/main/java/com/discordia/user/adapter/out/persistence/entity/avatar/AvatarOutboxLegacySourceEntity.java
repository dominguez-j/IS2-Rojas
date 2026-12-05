package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

/** Vínculo de auditoría: no modifica el contenido ni el estado del evento original. */
@Entity
@Table(
    name = "avatar_outbox_legacy_source",
    uniqueConstraints = @UniqueConstraint(columnNames = "source_event_id"))
@Getter
@NoArgsConstructor
public class AvatarOutboxLegacySourceEntity {
  @EmbeddedId private SourceIdentity id;

  /** Identidad compuesta entre el evento v3 y el evento histórico que lo originó. */
  @Embeddable
  @Getter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class SourceIdentity implements Serializable {
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "source_event_id", nullable = false)
    private UUID sourceEventId;
  }
}
