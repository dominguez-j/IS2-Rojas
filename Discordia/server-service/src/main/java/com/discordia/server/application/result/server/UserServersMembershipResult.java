package com.discordia.server.application.result.server;

import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public sealed interface UserServersMembershipResult {
  Username username();

  Map<String, Object> context();

  record Resolved(Username username, List<UUID> serverIds, Map<String, Object> context)
      implements UserServersMembershipResult {
    public Resolved {
      serverIds = List.copyOf(serverIds);
      if (serverIds.stream().distinct().count() != serverIds.size())
        throw new IllegalArgumentException("Duplicate server ids");
    }
  }

  record Failed(Username username, Map<String, Object> context)
      implements UserServersMembershipResult {}
}
