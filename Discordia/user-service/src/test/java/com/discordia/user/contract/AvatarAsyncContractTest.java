package com.discordia.user.contract;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.contract.AvatarContractVault;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AvatarAsyncContractTest {
  @Test
  void deletionSchemasHaveOnlyTheSevenPublicFieldsAndCurrentVersions() throws Exception {
    var document =
        JsonMapper.builder()
            .build()
            .readTree(Files.readString(Path.of("docs/asyncapi/asyncapi.json")));
    var schemas = document.get("components").get("schemas");
    var request = schemas.get("AvatarObjectsDeletionRequested");
    var completion = schemas.get("AvatarObjectsDeletionCompleted");
    assertThat(request.get("required")).hasSize(7);
    assertThat(completion.get("required")).hasSize(7);
    for (var schema : List.of(request, completion)) {
      assertThat(schema.get("properties").has("objects")).isFalse();
      assertThat(schema.get("properties").has("request_no")).isTrue();
      assertThat(schema.get("additionalProperties").asBoolean()).isFalse();
    }
    assertThat(request.get("properties").get("event_type").toString())
        .contains(AvatarContractVault.DELETION_REQUESTED);
    assertThat(completion.get("properties").get("event_type").toString())
        .contains(AvatarContractVault.DELETION_COMPLETED);
  }
}
