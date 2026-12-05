package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Mapeo JPA de message_attachment_cleanup_dispatch. */
@Entity
@Table(name = "message_attachment_cleanup_dispatch")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AttachmentCleanupDispatchEntity {
  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(name = "eligible_at")
  private Instant eligibleAt;

  @Column(name = "next_dispatch_at")
  private Instant nextDispatchAt;

  @Column(name = "dispatch_token")
  private UUID dispatchToken;

  @Column(name = "dispatch_lease_until")
  private Instant dispatchLeaseUntil;

  @Column(name = "last_confirmed_at")
  private Instant lastConfirmedAt;

  @Column(name = "closure_state")
  private String closureState;

  @Column(name = "next_attempt_at")
  private Instant nextAttemptAt;

  @Column(name = "execution_token")
  private UUID executionToken;

  @Column(name = "execution_lease_until")
  private Instant executionLeaseUntil;

  @Column(name = "execution_failures")
  private int executionFailures;
}
