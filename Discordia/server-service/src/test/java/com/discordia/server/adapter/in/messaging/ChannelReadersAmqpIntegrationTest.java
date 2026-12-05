package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.discordia.server.adapter.messaging.contract.ChannelReadersContract;
import com.discordia.server.adapter.messaging.contract.ChannelReadersContract.Request;
import com.discordia.server.adapter.messaging.contract.ChannelReadersContract.RequestPayload;
import com.discordia.server.application.usecase.channel.ResolveChannelReadersService;
import com.discordia.server.application.usecase.channel.ResolveChannelReadersService.Page;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "SS_TEST_LAVINMQ_URL", matches = ".+")
@SpringBootTest(
    args =
        "--spring.config.location=file:src/main/resources/application.yml,classpath:/application.yml")
class ChannelReadersAmqpIntegrationTest {
  private static final String REQUEST_QUEUE = "test.channel.readers." + UUID.randomUUID();
  @Autowired private RabbitTemplate rabbit;
  @Autowired private ObjectMapper json;
  @MockitoBean private ResolveChannelReadersService query;

  @DynamicPropertySource
  static void broker(DynamicPropertyRegistry registry) {
    registry.add("spring.rabbitmq.addresses", () -> System.getenv("SS_TEST_LAVINMQ_URL"));
    registry.add("channel-readers.queue", () -> REQUEST_QUEUE);
  }

  @Test
  void sendsRequestAndReceivesCorrelatedResponseThroughLavinMq() {
    var admin = new RabbitAdmin(rabbit);
    var witness = new AnonymousQueue();
    var events = new TopicExchange("server.events");
    admin.declareExchange(events);
    admin.declareQueue(witness);
    admin.declareBinding(
        BindingBuilder.bind(witness).to(events).with(ChannelReadersContract.RESPONSE_KEY));
    try {
      UUID requestId = UUID.randomUUID();
      UUID serverId = UUID.randomUUID();
      UUID channelId = UUID.randomUUID();
      when(query.execute(serverId, channelId, null))
          .thenReturn(Optional.of(new Page(List.of("ana"), null)));
      var request =
          new Request(
              requestId,
              "notifications",
              "channel-readers-request",
              1,
              new RequestPayload(serverId, channelId, null));
      rabbit.send(
          "request-to.server",
          ChannelReadersContract.REQUEST_KEY,
          new Message(json.writeValueAsBytes(request), new MessageProperties()));
      var response = rabbit.receive(witness.getName(), 5000);
      assertThat(response).isNotNull();
      assertThat(response.getMessageProperties().getCorrelationId())
          .isEqualTo(requestId.toString());
      var payload = json.readTree(response.getBody()).path("payload");
      assertThat(payload.path("usernames").get(0).asText()).isEqualTo("ana");
      assertThat(payload.path("nextCursor").isNull()).isTrue();
    } finally {
      admin.deleteQueue(witness.getName());
    }
  }
}
