package com.discordia.server.adapter.messaging.contract;

import static org.assertj.core.api.Assertions.*;

import com.discordia.server.application.result.server.UserServersMembershipResult;
import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class UserServersMembershipContractTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void mapsARequestFromAnotherServiceAndPreservesItsContext() {
    var context =
        Map.<String, Object>of(
            "notification", Map.of("type", "thumbnail-refresh", "username", "mateo"));
    var request =
        new UserServersMembershipRequest(
            UUID.randomUUID(),
            "another-service",
            ServerMembershipContract.REQUEST_TYPE,
            1,
            new UserServersMembershipRequest.Payload("mateo", context));
    var restored =
        json.readValue(json.writeValueAsBytes(request), UserServersMembershipRequest.class);
    assertThat(restored).isEqualTo(request);
    assertThat(restored.toQuery().requestId()).isEqualTo(request.eventId());
    assertThat(restored.toQuery().username()).isEqualTo(new Username("mateo"));
    assertThat(restored.toQuery().context()).isEqualTo(context);
  }

  @Test
  void serializesResolvedAndFailedResultsUsingDifferentShapes() {
    UUID requestId = UUID.randomUUID();
    var resolved =
        UserServersMembershipResponse.fromResult(
            UUID.randomUUID(),
            requestId,
            new UserServersMembershipResult.Resolved(new Username("mateo"), List.of(), null));
    var failed =
        UserServersMembershipResponse.fromResult(
            UUID.randomUUID(),
            requestId,
            new UserServersMembershipResult.Failed(new Username("mateo"), null));
    var resolvedJson = json.readTree(json.writeValueAsBytes(resolved));
    var failedJson = json.readTree(json.writeValueAsBytes(failed));
    assertThat(resolvedJson.path("payload").path("serverIds").isArray()).isTrue();
    assertThat(resolvedJson.path("payload").has("errorCode")).isFalse();
    assertThat(failedJson.path("payload").has("serverIds")).isFalse();
    assertThat(failedJson.path("payload").path("errorCode").asText())
        .isEqualTo("membership_lookup_failed");
    assertThat(
            json.readValue(json.writeValueAsBytes(resolved), UserServersMembershipResponse.class))
        .isEqualTo(resolved);
    assertThat(json.readValue(json.writeValueAsBytes(failed), UserServersMembershipResponse.class))
        .isEqualTo(failed);
    assertThat(failed.correlationId()).isEqualTo(requestId);
  }

  @Test
  void rejectsAmbiguousResultsAndUnsupportedVersions() {
    UUID server = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new UserServersMembershipResponse.Payload(
                    "mateo", "resolved", List.of(server, server), null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new UserServersMembershipResponse.Payload(
                    "mateo", "failed", List.of(), "membership_lookup_failed", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new UserServersMembershipRequest(
                    UUID.randomUUID(),
                    "messaging",
                    ServerMembershipContract.REQUEST_TYPE,
                    2,
                    new UserServersMembershipRequest.Payload("mateo", null)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
