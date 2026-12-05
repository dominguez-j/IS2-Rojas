package com.discordia.bis.adapter.out.persistence.entity;

import com.discordia.bis.application.model.valueObject.DeletionRequestState;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Mapeo de deletion_request; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(name = "deletion_request")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DeletionRequestEntity {
  /** Mantiene juntos los campos del cierre, requeridos por el CHECK de la tabla. */
  public void complete(Instant at) {
    state = DeletionRequestState.COMPLETED;
    completedAt = at.truncatedTo(ChronoUnit.MICROS);
  }

  @Id
  @Column(name = "deletion_id", nullable = false)
  private UUID deletionId;

  @Column(name = "upload_id", nullable = false)
  private UUID uploadId;

  @Column(name = "latest_request_no", nullable = false)
  private long latestRequestNo;

  @Column(name = "not_before", nullable = false)
  private Instant notBefore;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "scope")
  private String scope;

  /** Ubicaciones internas de la familia; no forman parte del mensaje público. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "locations", nullable = false)
  private String locations;

  @Enumerated(EnumType.STRING)
  @Column(name = "state", nullable = false, columnDefinition = "text")
  private DeletionRequestState state;

  @Column(name = "completed_at", nullable = true)
  private Instant completedAt;

  @Column(name = "reason", nullable = true, columnDefinition = "text")
  private String reason;

  /** Tipo de carga: fija la familia admitida y el contrato con que se confirma la baja. */
  @Enumerated(EnumType.STRING)
  @Column(name = "upload_kind", nullable = false, columnDefinition = "text")
  private UploadKind kind;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (notBefore != null) notBefore = notBefore.truncatedTo(ChronoUnit.MICROS);
    if (completedAt != null) completedAt = completedAt.truncatedTo(ChronoUnit.MICROS);
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "upload_id", insertable = false, updatable = false)
  private UploadControlEntity upload;
}
