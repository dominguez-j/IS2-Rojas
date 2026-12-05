package com.discordia.server.adapter.out.persistence.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerDeletionJobRepository extends JpaRepository<ServerDeletionJobEntity, UUID> {

  boolean existsByServerId(UUID serverId);

  @Query(
      value =
          """
          SELECT *
          FROM server_deletion_jobs
          WHERE status = 'PENDING'
             OR (status = 'PROCESSING'
                 AND (lease_expires_at IS NULL OR lease_expires_at <= :now))
          ORDER BY requested_at ASC
          LIMIT :batchSize
          FOR UPDATE SKIP LOCKED
          """,
      nativeQuery = true)
  List<ServerDeletionJobEntity> findClaimable(
      @Param("now") Instant now, @Param("batchSize") int batchSize);

  @Modifying
  @Query(
      "update ServerDeletionJobEntity j "
          + "set j.leaseExpiresAt = :leaseUntil "
          + "where j.jobId = :jobId and j.ownerToken = :ownerToken "
          + "and j.status = :processingStatus")
  int renewLease(
      @Param("jobId") UUID jobId,
      @Param("ownerToken") UUID ownerToken,
      @Param("leaseUntil") Instant leaseUntil,
      @Param("processingStatus") ServerDeletionJobStatus processingStatus);

  @Modifying
  @Query(
      "update ServerDeletionJobEntity j "
          + "set j.status = :completedStatus, j.completedAt = :completedAt, "
          + "j.ownerToken = null, j.leaseExpiresAt = null "
          + "where j.jobId = :jobId and j.ownerToken = :ownerToken "
          + "and j.status = :processingStatus")
  int markCompleted(
      @Param("jobId") UUID jobId,
      @Param("ownerToken") UUID ownerToken,
      @Param("completedAt") Instant completedAt,
      @Param("processingStatus") ServerDeletionJobStatus processingStatus,
      @Param("completedStatus") ServerDeletionJobStatus completedStatus);
}
