package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Mapeo JPA de worker_dispatch_recovery. */
@Entity
@Table(name = "worker_dispatch_recovery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkerDispatchRecoveryEntity {
  @Id private String kind;

  @Column(name = "next_scan_at")
  private Instant nextScanAt;
}
