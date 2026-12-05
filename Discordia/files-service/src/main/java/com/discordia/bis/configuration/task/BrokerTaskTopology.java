package com.discordia.bis.configuration.task;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;

/** Topología LavinMQ común para señales durables y diferidas. */
public final class BrokerTaskTopology {
  private BrokerTaskTopology() {}

  public static Declarables declare(
      String exchangeName,
      String queueName,
      String route,
      String deadExchange,
      String deadQueue,
      String observerQueue) {
    var work = new DirectExchange(exchangeName, true, false);
    work.setDelayed(true);
    var dead = new DirectExchange(deadExchange, true, false);
    var queue =
        QueueBuilder.durable(queueName)
            .deadLetterExchange(dead.getName())
            .deadLetterRoutingKey(route)
            .withArgument("x-delivery-limit", 20)
            .withArgument("x-delayed-retry-min", 1000)
            .withArgument("x-delayed-retry-max", 30000)
            .withArgument("x-consumer-timeout", 300000)
            .build();
    var dlq = QueueBuilder.durable(deadQueue).build();
    var alerts = QueueBuilder.durable(observerQueue).build();
    return new Declarables(
        work,
        dead,
        queue,
        dlq,
        alerts,
        BindingBuilder.bind(queue).to(work).with(route),
        BindingBuilder.bind(dlq).to(dead).with(route),
        BindingBuilder.bind(alerts).to(dead).with(route));
  }
}
