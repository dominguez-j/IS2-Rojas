package com.discordia.server.configuration;

import com.discordia.server.adapter.messaging.contract.ChannelReadersContract;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "channel-readers", name = "enabled", havingValue = "true")
public class ChannelReadersMessagingConfiguration {
  @Bean
  Declarables channelReadersTopology(
      ServerMembershipProperties membership,
      @Value("${channel-readers.queue:server.channel.readers.v1}") String queueName) {
    var exchange = new TopicExchange(membership.requestsExchange(), true, false);
    var queue = new Queue(queueName, true);
    return new Declarables(
        exchange,
        queue,
        BindingBuilder.bind(queue).to(exchange).with(ChannelReadersContract.REQUEST_KEY));
  }
}
