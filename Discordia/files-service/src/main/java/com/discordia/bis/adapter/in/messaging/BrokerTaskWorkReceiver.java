package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
abstract class BrokerTaskWorkReceiver {
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private final Consumer<UUID> work;
  private final BrokerTaskFlow flow;
  private final TaskExecutor executor;

  protected BrokerTaskWorkReceiver(
      BrokerTaskFlow flow, Consumer<UUID> work, TaskExecutor executor) {
    this.flow = flow;
    this.work = work;
    this.executor = executor;
  }

  protected void handleDelivery(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    UUID id;
    try {
      if (message.getBody().length > 256) throw new IllegalArgumentException();
      id = json.readValue(message.getBody(), Signal.class).taskId();
      if (id == null || !id.toString().equals(message.getMessageProperties().getMessageId()))
        throw new IllegalArgumentException();
    } catch (RuntimeException invalid) {
      log.atWarn()
          .addKeyValue("error.code", flow.name() + "_SIGNAL_INVALID")
          .log("Invalid task signal");
      channel.basicReject(tag, false);
      return;
    }

    try {
      if (!execute(id)) {
        channel.basicNack(tag, false, true);
        return;
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      channel.basicNack(tag, false, true);
      return;
    } catch (ExecutionException | RuntimeException failure) {
      log.atWarn()
          .addKeyValue("task_id", id)
          .addKeyValue("message_id", id)
          .addKeyValue("delivery_count", deliveryCount(message))
          .addKeyValue("error.code", flow.name() + "_DELIVERY_FAILED")
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Task delivery will be retried by the broker");
      channel.basicNack(tag, false, true);
      return;
    }
    channel.basicAck(tag, false);
  }

  private boolean execute(UUID id) throws InterruptedException, ExecutionException {
    var execution =
        new FutureTask<Void>(
            () -> {
              work.accept(id);
              return null;
            });
    try (var capacity = executor.reserve()) {
      if (capacity.size() == 0) return false;
      capacity.execute(execution);
    }
    execution.get();
    return true;
  }

  protected void handleDeadLetter(Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    Object reason = properties.getHeaders().get("x-first-death-reason");
    if (reason != null && "delivery_limit".equals(reason.toString())) {
      log.atError()
          .addKeyValue("error.code", flow.name() + "_DELIVERIES_EXHAUSTED")
          .addKeyValue("message_id", safeMessageId(properties.getMessageId()))
          .addKeyValue("delivery_count", deliveryCount(message))
          .log("LavinMQ exhausted task deliveries and sent the signal to the DLQ");
    }
    channel.basicAck(properties.getDeliveryTag(), false);
  }

  private static int deliveryCount(Message message) {
    Object count = message.getMessageProperties().getHeaders().get("x-delivery-count");
    return count instanceof Number number ? number.intValue() : 0;
  }

  private static String safeMessageId(String value) {
    try {
      return value == null ? "MISSING" : UUID.fromString(value).toString();
    } catch (IllegalArgumentException invalid) {
      return "INVALID";
    }
  }

  private record Signal(@JsonProperty("task_id") UUID taskId) {}
}
