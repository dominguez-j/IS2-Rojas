package com.discordia.server.configuration;

import com.discordia.server.adapter.messaging.contract.PushPermissionsContract;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PushPermissionsMessagingConfiguration {
  @Bean
  Declarables pushPermissionsTopology(ServerMembershipProperties properties) {
    var requests = new TopicExchange(properties.requestsExchange(), true, false);
    var queue = new Queue(PushPermissionsContract.QUEUE, true);
    var topology =
        new ArrayList<Declarable>(
            List.of(
                requests,
                queue,
                BindingBuilder.bind(queue)
                    .to(requests)
                    .with(PushPermissionsContract.REQUEST_READERS),
                BindingBuilder.bind(queue)
                    .to(requests)
                    .with(PushPermissionsContract.REQUEST_MEMBERSHIP),
                BindingBuilder.bind(queue)
                    .to(requests)
                    .with(PushPermissionsContract.ACKNOWLEDGEMENT),
                BindingBuilder.bind(queue)
                    .to(requests)
                    .with(PushPermissionsContract.GENERATION_RESULT),
                BindingBuilder.bind(queue)
                    .to(requests)
                    .with(PushPermissionsContract.INTERNAL_WAKE)));
    for (int minutes : List.of(15, 30, 45, 60)) {
      String key = PushPermissionsContract.retryKey(minutes);
      var delayed =
          QueueBuilder.durable(key)
              .ttl(Math.toIntExact(Duration.ofMinutes(minutes).toMillis()))
              .deadLetterExchange(requests.getName())
              .deadLetterRoutingKey(PushPermissionsContract.INTERNAL_WAKE)
              .build();
      topology.add(delayed);
      topology.add(BindingBuilder.bind(delayed).to(requests).with(key));
    }
    return new Declarables(topology);
  }
}
