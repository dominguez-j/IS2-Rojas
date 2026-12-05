package com.discordia.server.adapter.messaging.contract;

import com.discordia.server.domain.model.Username;
import java.util.UUID;

public final class ChannelReadersContract {
  public static final String REQUEST_KEY = "server.channel.readers.v1";
  public static final String RESPONSE_KEY = "server.channel.readers-response.notifications.v1";

  private ChannelReadersContract() {}

  public record Request(
      UUID eventId, String source, String type, int version, RequestPayload payload) {
    public Request {
      if (eventId == null
          || !"notifications".equals(source)
          || !"channel-readers-request".equals(type)
          || version != 1
          || payload == null) {
        throw new IllegalArgumentException("Invalid channel readers request");
      }
    }
  }

  public record RequestPayload(UUID serverId, UUID channelId, String cursor) {
    public RequestPayload {
      if (serverId == null
          || channelId == null
          || (cursor != null && !cursor.equals(new Username(cursor).value()))) {
        throw new IllegalArgumentException("Invalid channel readers payload");
      }
    }
  }
}
