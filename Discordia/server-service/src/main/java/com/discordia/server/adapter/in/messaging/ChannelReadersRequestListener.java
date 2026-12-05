package com.discordia.server.adapter.in.messaging;

import com.discordia.server.adapter.messaging.contract.ChannelReadersContract;
import com.discordia.server.adapter.messaging.contract.ChannelReadersContract.Request;
import com.discordia.server.application.usecase.channel.ResolveChannelReadersService;
import com.discordia.server.configuration.ServerEventsProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(prefix = "channel-readers", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public final class ChannelReadersRequestListener {
  private static final Logger LOG = LoggerFactory.getLogger(ChannelReadersRequestListener.class);
  private final ObjectMapper json;
  private final ResolveChannelReadersService query;
  private final RabbitTemplate rabbit;
  private final ServerEventsProperties events;

  @RabbitListener(
      queues = "${channel-readers.queue:server.channel.readers.v1}",
      containerFactory = "serverMembershipListenerFactory")
  public void onRequest(Message message) {
    if (!ChannelReadersContract.REQUEST_KEY.equals(
        message.getMessageProperties().getReceivedRoutingKey())) {
      return;
    }
    Request request;
    try {
      request = json.readValue(message.getBody(), Request.class);
      if (request == null) throw new IllegalArgumentException("Missing request");
    } catch (RuntimeException invalid) {
      LOG.warn("channel_readers.request_discarded");
      return;
    }

    var input = request.payload();
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("serverId", input.serverId());
    result.put("channelId", input.channelId());
    try {
      var page = query.execute(input.serverId(), input.channelId(), input.cursor());
      if (page.isEmpty()) {
        result.put("status", "not_found");
      } else {
        result.put("status", "resolved");
        result.put("usernames", page.get().usernames());
        result.put("nextCursor", page.get().nextCursor());
      }
    } catch (RuntimeException failure) {
      LOG.warn("channel_readers.lookup_failed requestId={}", request.eventId());
      result.put("status", "failed");
    }
    publish(request.eventId(), result);
  }

  private void publish(UUID requestId, Map<String, Object> result) {
    UUID eventId = UUID.randomUUID();
    try {
      var body =
          Map.of(
              "eventId",
              eventId,
              "source",
              "server",
              "type",
              "channel-readers-response",
              "version",
              1,
              "correlationId",
              requestId,
              "payload",
              result);
      var response =
          MessageBuilder.withBody(json.writeValueAsBytes(body))
              .setContentType(MessageProperties.CONTENT_TYPE_JSON)
              .setMessageId(eventId.toString())
              .setCorrelationId(requestId.toString())
              .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
              .build();
      rabbit.send(events.exchange(), ChannelReadersContract.RESPONSE_KEY, response);
    } catch (RuntimeException failure) {
      LOG.warn("channel_readers.response_discarded requestId={}", requestId);
    }
  }
}
