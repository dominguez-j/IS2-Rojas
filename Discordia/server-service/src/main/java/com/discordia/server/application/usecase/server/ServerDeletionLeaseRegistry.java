package com.discordia.server.application.usecase.server;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

@Component
public class ServerDeletionLeaseRegistry {

  private final ConcurrentMap<UUID, UUID> claims = new ConcurrentHashMap<>();

  public void register(UUID jobId, UUID claimToken) {
    claims.put(jobId, claimToken);
  }

  public void unregister(UUID jobId) {
    claims.remove(jobId);
  }

  public List<Claim> activeClaims() {
    return claims.entrySet().stream()
        .map(entry -> new Claim(entry.getKey(), entry.getValue()))
        .toList();
  }

  public record Claim(UUID jobId, UUID claimToken) {}
}
