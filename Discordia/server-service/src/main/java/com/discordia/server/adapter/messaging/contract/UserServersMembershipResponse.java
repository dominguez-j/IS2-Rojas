package com.discordia.server.adapter.messaging.contract;

import com.discordia.server.application.result.server.UserServersMembershipResult;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record UserServersMembershipResponse(
    UUID eventId, String source, String type, int version, UUID correlationId, Payload payload) {
  public UserServersMembershipResponse {
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(correlationId);
    Objects.requireNonNull(payload);
    ServerMembershipContract.require("server".equals(source), "Invalid source");
    ServerMembershipContract.require(
        ServerMembershipContract.RESPONSE_TYPE.equals(type), "Invalid type");
    ServerMembershipContract.require(
        version == ServerMembershipContract.VERSION, "Invalid version");
  }

  public static UserServersMembershipResponse fromResult(
      UUID eventId, UUID correlationId, UserServersMembershipResult result) {
    var payload =
        switch (result) {
          case UserServersMembershipResult.Resolved resolved ->
              new Payload(
                  resolved.username().value(),
                  "resolved",
                  resolved.serverIds(),
                  null,
                  resolved.context());
          case UserServersMembershipResult.Failed failed ->
              new Payload(
                  failed.username().value(),
                  "failed",
                  null,
                  "membership_lookup_failed",
                  failed.context());
        };
    return new UserServersMembershipResponse(
        eventId, "server", ServerMembershipContract.RESPONSE_TYPE, 1, correlationId, payload);
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Payload(
      String username,
      String status,
      List<UUID> serverIds,
      String errorCode,
      Map<String, Object> context) {
    public Payload {
      ServerMembershipContract.username(username);
      ServerMembershipContract.require(
          "resolved".equals(status) || "failed".equals(status), "Invalid status");
      if ("resolved".equals(status)) {
        Objects.requireNonNull(serverIds);
        serverIds = List.copyOf(serverIds);
        ServerMembershipContract.require(
            serverIds.stream().distinct().count() == serverIds.size() && errorCode == null,
            "Invalid resolved result");
      } else {
        ServerMembershipContract.require(
            serverIds == null && "membership_lookup_failed".equals(errorCode),
            "Invalid failed result");
      }
      context = ServerMembershipContract.context(context);
    }
  }
}
