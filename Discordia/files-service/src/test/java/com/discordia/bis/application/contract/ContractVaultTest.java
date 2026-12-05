package com.discordia.bis.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.application.port.out.ContractVault;
import org.junit.jupiter.api.Test;

class ContractVaultTest {
  @Test
  void messagingIdentifiersPreserveThePublishedContract() {
    assertThat(ContractVault.EVENTS_EXCHANGE).isEqualTo("avatar.events");
    assertThat(ContractVault.COMMANDS_EXCHANGE).isEqualTo("avatar.commands");
    assertThat(ContractVault.DEAD_LETTER_EXCHANGE).isEqualTo("avatar.dlx");
    assertThat(ContractVault.VALIDATION_COMPLETED_EVENT_TYPE)
        .isEqualTo("AvatarValidationCompleted.v1");
    assertThat(ContractVault.VALIDATION_COMPLETED_ROUTING_KEY).isEqualTo("avatar.validated.v1");
    assertThat(ContractVault.DELETION_REQUESTED_EVENT_TYPE)
        .isEqualTo("AvatarObjectsDeletionRequested.v3");
    assertThat(ContractVault.DELETION_REQUESTED_ROUTING_KEY).isEqualTo("avatar.delete.v3");
    assertThat(ContractVault.DELETION_COMPLETED_EVENT_TYPE)
        .isEqualTo("AvatarObjectsDeletionCompleted.v2");
    assertThat(ContractVault.DELETION_COMPLETED_ROUTING_KEY).isEqualTo("avatar.deleted.v2");
    assertThat(ContractVault.DELETION_COMPLETED_OUTCOME).isEqualTo("COMPLETED");
    assertThat(ContractVault.DELETION_QUEUE).isEqualTo("bis.avatar.deletion.v3");
    assertThat(ContractVault.DELETION_DEAD_LETTER_QUEUE).isEqualTo("bis.avatar.deletion.v3.dlq");
    assertThat(ContractVault.DELETION_DEAD_LETTER_ROUTING_KEY)
        .isEqualTo("bis.avatar.deletion.v3.dlq");
    assertThat(ContractVault.GCS_FINALIZE_EVENT_TYPE).isEqualTo("OBJECT_FINALIZE");
    assertThat(ContractVault.GCS_NOTIFICATION_PAYLOAD_FORMAT).isEqualTo("JSON_API_V1");
    assertThat(ContractVault.DELETION_MARKER_CONTENT_TYPE)
        .isEqualTo("application/x-bis-deletion-marker");
  }
}
