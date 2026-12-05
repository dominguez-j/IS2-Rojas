package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Snapshot JSON de coordinación; la reserva y el contador pertenecen a worker_task. */
@Entity
@Table(name = "thumbnail_generation")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ThumbnailGenerationEntity {
  @Id
  @Column(name = "upload_id", nullable = false)
  private UUID uploadId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
  private String payload;
}
