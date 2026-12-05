package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.ownership.InvalidOwnershipTransferTargetException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAccessDeniedException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotPendingException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OwnershipTransferTest {

  private static final UUID TRANSFER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant CREATED_AT = Instant.parse("2026-10-01T10:00:00Z");
  private static final Instant RESPONDED_AT = Instant.parse("2026-10-01T11:00:00Z");

  private OwnershipTransfer pending() {
    return OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, "owner", "juan", CREATED_AT);
  }

  @Test
  void requestCreatesPendingTransferWithNormalizedUsernames() {
    OwnershipTransfer transfer =
        OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, " Owner ", "JUAN", CREATED_AT);

    assertThat(transfer.fromUsername()).isEqualTo("owner");
    assertThat(transfer.toUsername()).isEqualTo("juan");
    assertThat(transfer.status()).isEqualTo(OwnershipTransfer.Status.PENDING);
    assertThat(transfer.isPending()).isTrue();
    assertThat(transfer.createdAt()).isEqualTo(CREATED_AT);
    assertThat(transfer.respondedAt()).isNull();
  }

  @Test
  void requestRejectsTransferToTheOwnerItself() {
    assertThatThrownBy(
            () -> OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, "owner", "OWNER", CREATED_AT))
        .isInstanceOf(InvalidOwnershipTransferTargetException.class);
  }

  @Test
  void recipientCanAcceptPendingTransfer() {
    OwnershipTransfer accepted = pending().accept("juan", RESPONDED_AT);

    assertThat(accepted.status()).isEqualTo(OwnershipTransfer.Status.ACCEPTED);
    assertThat(accepted.respondedAt()).isEqualTo(RESPONDED_AT);
    assertThat(accepted.isPending()).isFalse();
  }

  @Test
  void recipientCanRejectPendingTransfer() {
    OwnershipTransfer rejected = pending().reject("juan", RESPONDED_AT);

    assertThat(rejected.status()).isEqualTo(OwnershipTransfer.Status.REJECTED);
    assertThat(rejected.respondedAt()).isEqualTo(RESPONDED_AT);
  }

  @Test
  void onlyTheRecipientCanRespond() {
    assertThatThrownBy(() -> pending().accept("owner", RESPONDED_AT))
        .isInstanceOf(OwnershipTransferAccessDeniedException.class);
    assertThatThrownBy(() -> pending().reject("otro", RESPONDED_AT))
        .isInstanceOf(OwnershipTransferAccessDeniedException.class);
  }

  @Test
  void transferCanBeRespondedOnlyOnce() {
    OwnershipTransfer rejected = pending().reject("juan", RESPONDED_AT);

    assertThatThrownBy(() -> rejected.accept("juan", RESPONDED_AT))
        .isInstanceOf(OwnershipTransferNotPendingException.class)
        .hasMessage("The ownership transfer was already rejected");
  }
}
