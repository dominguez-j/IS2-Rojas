package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.server.application.usecase.channel.ResolveChannelReadersService;
import com.discordia.server.application.usecase.channel.ResolveChannelReadersService.Page;
import com.discordia.server.configuration.ServerEventsProperties;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

class ChannelReadersRequestListenerTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final ResolveChannelReadersService query = mock(ResolveChannelReadersService.class);
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final ChannelReadersRequestListener listener =
      new ChannelReadersRequestListener(
          json, query, rabbit, new ServerEventsProperties(null, null));
  private final UUID id = UUID.randomUUID();
  private final UUID server = UUID.randomUUID();
  private final UUID channel = UUID.randomUUID();

  @Test
  void publishesCorrelatedPageToNotifications() {
    when(query.execute(server, channel, "ana"))
        .thenReturn(java.util.Optional.of(new Page(List.of("bruno"), "carla")));
    listener.onRequest(request("notifications", "ana"));
    var response = captureResponse();
    assertThat(response.getMessageProperties().getCorrelationId()).isEqualTo(id.toString());
    var body = json.readTree(response.getBody());
    assertThat(body.path("correlationId").asText()).isEqualTo(id.toString());
    assertThat(body.path("payload").path("status").asText()).isEqualTo("resolved");
    assertThat(body.path("payload").path("usernames").get(0).asText()).isEqualTo("bruno");
    assertThat(body.path("payload").path("nextCursor").asText()).isEqualTo("carla");
  }

  @Test
  void discardsOtherSourcesAndInvalidCursors() {
    listener.onRequest(request("messaging", "ana"));
    listener.onRequest(request("notifications", " "));
    verifyNoInteractions(query, rabbit);
  }

  @Test
  void distinguishesMissingChannelFromLookupFailure() {
    when(query.execute(server, channel, null))
        .thenReturn(java.util.Optional.empty())
        .thenThrow(new IllegalStateException());
    var request = request("notifications", null);
    listener.onRequest(request);
    assertThat(json.readTree(captureResponse().getBody()).path("payload").path("status").asText())
        .isEqualTo("not_found");
    reset(rabbit);
    listener.onRequest(request);
    assertThat(json.readTree(captureResponse().getBody()).path("payload").path("status").asText())
        .isEqualTo("failed");
  }

  private Message captureResponse() {
    var response = ArgumentCaptor.forClass(Message.class);
    verify(rabbit)
        .send(
            eq("server.events"),
            eq("server.channel.readers-response.notifications.v1"),
            response.capture());
    return response.getValue();
  }

  private Message request(String source, String cursor) {
    var body =
        """
        {"eventId":"%s","source":"%s","type":"channel-readers-request","version":1,
         "payload":{"serverId":"%s","channelId":"%s","cursor":%s}}
        """
            .formatted(
                id,
                source,
                server,
                channel,
                cursor == null ? "null" : json.writeValueAsString(cursor));
    return MessageBuilder.withBody(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))
        .setReceivedRoutingKey("server.channel.readers.v1")
        .build();
  }
}
