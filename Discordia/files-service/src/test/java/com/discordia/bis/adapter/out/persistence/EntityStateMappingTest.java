package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.application.model.valueObject.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EntityStateMappingTest {
  @Test
  void enumNamesPreserveTheValuesAcceptedByTheExistingSchema() {
    var expectedValues =
        Map.of(
            InboxState.class, List.of("ADMITTED", "COMPLETED", "FAILED", "CANCELLED"),
            PromotionState.class, List.of("UNCERTAIN", "COPIED", "NOT_COPIED", "CLEANED"),
            DeletionRequestState.class, List.of("ACTIVE", "EXHAUSTED", "COMPLETED"),
            OutboxState.class, List.of("PENDING", "SENT", "EXHAUSTED"),
            WorkerTaskState.class, List.of("READY", "RUNNING", "COMPLETED", "EXHAUSTED"));
    for (var mapping : expectedValues.entrySet()) {
      assertThat(mapping.getKey().getEnumConstants())
          .extracting(Enum::name)
          .containsExactlyElementsOf(mapping.getValue());
    }
  }
}
