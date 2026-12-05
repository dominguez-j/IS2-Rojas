package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.ownership.InvalidOwnershipTransferTargetException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAccessDeniedException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotPendingException;
import java.time.Instant;
import java.util.UUID;

/**
 * Solicitud del propietario para ceder el servidor a otro miembro. La propiedad no cambia al
 * crearla: queda pendiente hasta que el destinatario la acepta o la rechaza, y solo él puede
 * resolverla una única vez.
 */
public record OwnershipTransfer(
    UUID transferId,
    UUID serverId,
    String fromUsername,
    String toUsername,
    Status status,
    Instant createdAt,
    Instant respondedAt) {

  public enum Status {
    PENDING,
    ACCEPTED,
    REJECTED
  }

  public OwnershipTransfer {
    fromUsername = new Username(fromUsername).value();
    toUsername = new Username(toUsername).value();
  }

  public static OwnershipTransfer request(
      UUID transferId, UUID serverId, String fromUsername, String toUsername, Instant now) {
    OwnershipTransfer transfer =
        new OwnershipTransfer(
            transferId, serverId, fromUsername, toUsername, Status.PENDING, now, null);
    if (transfer.fromUsername().equals(transfer.toUsername())) {
      throw new InvalidOwnershipTransferTargetException(
          "The owner cannot transfer the server to themselves");
    }
    return transfer;
  }

  public boolean isPending() {
    return status == Status.PENDING;
  }

  public OwnershipTransfer accept(String actorUsername, Instant now) {
    return respond(actorUsername, Status.ACCEPTED, now);
  }

  public OwnershipTransfer reject(String actorUsername, Instant now) {
    return respond(actorUsername, Status.REJECTED, now);
  }

  private OwnershipTransfer respond(String actorUsername, Status outcome, Instant now) {
    if (!toUsername.equals(new Username(actorUsername).value())) {
      throw new OwnershipTransferAccessDeniedException(
          "Only the recipient can respond to the ownership transfer");
    }
    if (!isPending()) {
      throw new OwnershipTransferNotPendingException(
          "The ownership transfer was already " + status.name().toLowerCase());
    }
    return new OwnershipTransfer(
        transferId, serverId, fromUsername, toUsername, outcome, createdAt, now);
  }
}
