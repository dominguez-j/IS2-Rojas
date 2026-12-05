package com.discordia.server.adapter.messaging.contract;

import com.discordia.server.application.command.server.UserServersMembershipQuery;
import com.discordia.server.domain.model.Username;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record UserServersMembershipRequest(
    UUID eventId, String source, String type, int version, Payload payload) {
  public UserServersMembershipRequest {
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(payload);
    ServerMembershipContract.require(
        source != null && source.matches("[a-z][a-z0-9-]*"), "Invalid source");
    ServerMembershipContract.require(
        ServerMembershipContract.REQUEST_TYPE.equals(type), "Invalid type");
    ServerMembershipContract.require(
        version == ServerMembershipContract.VERSION, "Invalid version");
  }

  public UserServersMembershipQuery toQuery() {
    return new UserServersMembershipQuery(
        eventId, source, new Username(payload.username()), payload.context());
  }

  public record Payload(String username, Map<String, Object> context) {
    public Payload {
      ServerMembershipContract.username(username);
      context = ServerMembershipContract.context(context);
    }
  }
}
