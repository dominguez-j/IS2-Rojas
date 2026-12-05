package com.discordia.bis.application.contract;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.port.out.ContractVault;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class DeletionAsyncContractTest {
  @Test
  void asyncApiParsesAndDescribesUploadOnlyDeletionAndNumberedCompletion() throws Exception {
    Map<String, Object> document =
        new Yaml().load(Files.readString(Path.of("contracts/asyncapi.yaml")));
    var components = (Map<?, ?>) document.get("components");
    var schemas = (Map<?, ?>) components.get("schemas");
    var request = (Map<?, ?>) schemas.get("Deletion");
    var completion = (Map<?, ?>) schemas.get("DeletionResult");
    for (var schema : List.of(request, completion)) {
      assertThat((List<?>) schema.get("required")).hasSize(7);
      var properties = (Map<?, ?>) schema.get("properties");
      assertThat(properties.containsKey("objects")).isFalse();
      assertThat(properties.containsKey("request_no")).isTrue();
      assertThat(schema.get("additionalProperties")).isEqualTo(false);
    }
    assertThat(((Map<?, ?>) ((Map<?, ?>) request.get("properties")).get("event_type")).get("const"))
        .isEqualTo(ContractVault.DELETION_REQUESTED_EVENT_TYPE);
    assertThat(
            ((Map<?, ?>) ((Map<?, ?>) completion.get("properties")).get("event_type")).get("const"))
        .isEqualTo(ContractVault.DELETION_COMPLETED_EVENT_TYPE);
  }

  @Test
  void asyncApiDescribesEmojiDeletionWithTheSameShapeAndItsOwnTypes() throws Exception {
    Map<String, Object> document =
        new Yaml().load(Files.readString(Path.of("contracts/asyncapi.yaml")));
    var components = (Map<?, ?>) document.get("components");
    var schemas = (Map<?, ?>) components.get("schemas");
    var pairs = Map.of("Deletion", "EmojiDeletion", "DeletionResult", "EmojiDeletionResult");
    for (var pair : pairs.entrySet()) {
      var avatar = (Map<?, ?>) schemas.get(pair.getKey());
      var emoji = (Map<?, ?>) schemas.get(pair.getValue());
      assertThat(emoji.get("required")).isEqualTo(avatar.get("required"));
      assertThat(((Map<?, ?>) emoji.get("properties")).keySet())
          .isEqualTo(((Map<?, ?>) avatar.get("properties")).keySet());
    }
    assertThat(
            ((Map<?, ?>)
                    ((Map<?, ?>) ((Map<?, ?>) schemas.get("EmojiDeletion")).get("properties"))
                        .get("event_type"))
                .get("const"))
        .isEqualTo(ContractVault.EMOJI_DELETION_REQUESTED_EVENT_TYPE);
    assertThat(
            ((Map<?, ?>)
                    ((Map<?, ?>) ((Map<?, ?>) schemas.get("EmojiDeletionResult")).get("properties"))
                        .get("event_type"))
                .get("const"))
        .isEqualTo(ContractVault.EMOJI_DELETION_COMPLETED_EVENT_TYPE);
    var channels = (Map<?, ?>) document.get("channels");
    assertThat(((Map<?, ?>) channels.get("emojiDeletion")).get("address"))
        .isEqualTo(ContractVault.EMOJI_DELETION_REQUESTED_ROUTING_KEY);
    assertThat(((Map<?, ?>) channels.get("emojiDeletionResult")).get("address"))
        .isEqualTo(ContractVault.EMOJI_DELETION_COMPLETED_ROUTING_KEY);
  }
}
