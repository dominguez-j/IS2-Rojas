package com.discordia.server.adapter.out.persistence.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Reporte de moderación. {@code targetType} y {@code status} se persisten como su código. */
@Entity
@Table(name = "server_reports")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerReportEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "report_id")
  private Long reportId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "reporter", nullable = false, length = 22)
  private String reporter;

  @Column(name = "target_type", nullable = false, length = 8)
  private String targetType;

  @Column(name = "target_ref", nullable = false, length = 255)
  private String targetRef;

  @Column(name = "message_channel_id")
  private UUID messageChannelId;

  @Column(name = "reason", nullable = false, length = 512)
  private String reason;

  @Column(name = "context", length = 280)
  private String context;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "resolved_by", length = 22)
  private String resolvedBy;

  @Column(name = "resolved_at")
  private Instant resolvedAt;

  @Column(name = "action_taken", length = 64)
  private String actionTaken;

  @Column(name = "action_details", columnDefinition = "jsonb")
  @JdbcTypeCode(SqlTypes.JSON)
  private String actionDetails;
}
