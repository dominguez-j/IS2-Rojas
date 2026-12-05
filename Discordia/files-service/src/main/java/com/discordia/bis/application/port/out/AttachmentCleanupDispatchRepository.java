package com.discordia.bis.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Coordinates publication leases for the durable intents of attachment cleanup. */
public interface AttachmentCleanupDispatchRepository {
  /** One claimed intent and its database clock used to calculate the broker delay. */
  record Claim(UUID uploadId, UUID token, Instant eligibleAt, Instant claimedAt) {}

  /**
   * Claims due intents with the database clock inside the caller's short write transaction.
   *
   * @param uploadId restricts a request-triggered claim, empty for recovery
   * @param limit maximum number of rows to reserve
   * @return claims for the earliest due intents
   */
  List<Claim> claim(Optional<UUID> uploadId, int limit);

  /**
   * Reserves the next recovery window in the current transaction using the database clock.
   *
   * @return whether this replica acquired the window
   */
  boolean startRecovery();

  /**
   * Records broker confirmation only for the current lease. The intent can be recovered again if
   * the scheduled delivery never starts work.
   *
   * @param claim published intent and fencing token
   * @return whether the confirmation still owned its lease
   */
  boolean confirm(Claim claim);
}
