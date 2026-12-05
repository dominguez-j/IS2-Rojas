package com.discordia.server.adapter.messaging.contract;

import java.util.Objects;
import java.util.UUID;

/** Routing and message envelope for the NS permission snapshots. */
public final class PushPermissionsContract {
  public static final String REQUEST_READERS = "server.channel.readers.v2";
  public static final String REQUEST_MEMBERSHIP = "server.membership.user-servers.v2";
  public static final String RESPONSE_READERS = "server.channel.readers-response.notifications.v2";
  public static final String RESPONSE_MEMBERSHIP = "server.membership.user-servers-response.v2";
  public static final String AUTHORIZATION_CHANGED = "server.authorization.changed.v2";
  public static final String ACKNOWLEDGEMENT = "notifications.permissions.result.v2";
  public static final String GENERATION_RESULT = "notifications.permissions.generation-response.v2";
  public static final String GENERATION_PREFIX = "server.permissions.generation-";
  public static final String INTERNAL_WAKE = "server.push-permissions.wake.v2";
  public static final String QUEUE = "server.push-permissions.v2";

  public static String retryKey(int minutes) {
    return "server.push-permissions.retry." + minutes + ".v2";
  }

  private PushPermissionsContract() {}

  public record Request<T>(
      UUID eventId, String source, String type, int version, long generation, T payload) {
    public Request {
      Objects.requireNonNull(eventId);
      Objects.requireNonNull(payload);
      if (!"notifications".equals(source) || version != 2 || generation < 2) {
        throw new IllegalArgumentException("Invalid permission snapshot request");
      }
    }

    public void requireType(String expected) {
      if (!expected.equals(type)) throw new IllegalArgumentException("Unexpected request type");
    }
  }

  public record Readers(UUID serverId, UUID channelId, String cursor) {
    public Readers {
      Objects.requireNonNull(serverId);
      Objects.requireNonNull(channelId);
      if (cursor != null && cursor.length() > 22) {
        throw new IllegalArgumentException("Invalid readers cursor");
      }
    }
  }

  public record Membership(String username) {}

  public record Result(
      UUID eventId, UUID correlationId, int version, String source, String type, Outcome payload) {
    public Result {
      Objects.requireNonNull(eventId);
      Objects.requireNonNull(correlationId);
      Objects.requireNonNull(payload);
      if (version != 2
          || !"notifications".equals(source)
          || !"notifications.permissions.result".equals(type)) {
        throw new IllegalArgumentException("Invalid permission result");
      }
    }
  }

  public record GenerationResult(
      UUID eventId, UUID correlationId, int version, String source, String type, Outcome payload) {
    public GenerationResult {
      Objects.requireNonNull(eventId);
      Objects.requireNonNull(correlationId);
      Objects.requireNonNull(payload);
      if (version != 2
          || !"notifications".equals(source)
          || !"notifications.permissions.generation-response".equals(type)) {
        throw new IllegalArgumentException("Invalid permission generation result");
      }
    }
  }

  public record Outcome(String status, long generation, long adoptedGeneration) {
    public Outcome {
      if (status == null || generation < 1 || adoptedGeneration < 1) {
        throw new IllegalArgumentException("Invalid permission outcome");
      }
    }
  }
}
