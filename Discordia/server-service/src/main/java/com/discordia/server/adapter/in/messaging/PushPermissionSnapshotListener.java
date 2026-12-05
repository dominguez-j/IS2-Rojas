package com.discordia.server.adapter.in.messaging;

import com.discordia.server.adapter.messaging.contract.PushPermissionsContract;
import com.discordia.server.adapter.messaging.contract.PushPermissionsContract.Membership;
import com.discordia.server.adapter.messaging.contract.PushPermissionsContract.Readers;
import com.discordia.server.adapter.messaging.contract.PushPermissionsContract.Request;
import com.discordia.server.adapter.out.messaging.PushPermissionDeliveryWorker;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushGenerationJobs;
import com.discordia.server.adapter.out.persistence.permissions.PostgresPushPermissionDelivery;
import com.discordia.server.application.service.PushPermissionSnapshots;
import com.discordia.server.configuration.ServerEventsProperties;
import com.discordia.server.domain.model.Username;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PushPermissionSnapshotListener {
  private static final TypeReference<Request<Readers>> READERS = new TypeReference<>() {};
  private static final TypeReference<Request<Membership>> MEMBERSHIPS = new TypeReference<>() {};

  private final PushPermissionSnapshots snapshots;
  private final ServerEventsProperties events;
  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final PostgresPushPermissionDelivery delivery;
  private final PostgresPushGenerationJobs generationJobs;
  private final PushPermissionDeliveryWorker worker;

  @RabbitListener(
      queues = PushPermissionsContract.QUEUE,
      containerFactory = "serverMembershipListenerFactory")
  public void receive(Message message) {
    switch (message.getMessageProperties().getReceivedRoutingKey()) {
      case PushPermissionsContract.REQUEST_READERS -> readers(message);
      case PushPermissionsContract.REQUEST_MEMBERSHIP -> membership(message);
      case PushPermissionsContract.ACKNOWLEDGEMENT -> acknowledge(message);
      case PushPermissionsContract.GENERATION_RESULT -> generation(message);
      case PushPermissionsContract.INTERNAL_WAKE -> worker.wake();
      default -> log.warn("push.permissions.snapshot_key_discarded");
    }
  }

  private void acknowledge(Message message) {
    var result =
        parse(() -> json.readValue(message.getBody(), PushPermissionsContract.Result.class));
    if (result == null) return;
    switch (result.payload().status()) {
      case "applied" ->
          query(() -> delivery.acknowledge(result.correlationId(), result.payload().generation()));
      case "GENERACION_PASADA" ->
          query(
              () -> {
                generationJobs.requestSync(
                    result.correlationId(),
                    result.payload().generation(),
                    result.payload().adoptedGeneration());
                return null;
              });
      default -> log.warn("push.permissions.result_unexpected eventId={}", result.eventId());
    }
  }

  private void generation(Message message) {
    var result =
        parse(
            () ->
                json.readValue(message.getBody(), PushPermissionsContract.GenerationResult.class));
    if (result != null) {
      query(
          () -> {
            generationJobs.receive(
                result.correlationId(),
                result.payload().status(),
                result.payload().generation(),
                result.payload().adoptedGeneration());
            return null;
          });
    }
  }

  private void readers(Message message) {
    Request<Readers> request =
        parse(
            () -> {
              var parsed = json.readValue(message.getBody(), READERS);
              parsed.requireType("channel-readers-request");
              return parsed;
            });
    if (request == null) return;
    var input = request.payload();
    query(
            () ->
                snapshots.readers(
                    request.generation(), input.serverId(), input.channelId(), input.cursor()))
        .ifPresent(
            snapshot -> {
              Map<String, Object> payload = new LinkedHashMap<>();
              payload.put("serverId", input.serverId());
              payload.put("channelId", input.channelId());
              if (snapshot.data().isPresent()) {
                var page = snapshot.data().orElseThrow();
                payload.put("status", "resolved");
                payload.put("usernames", page.usernames());
                payload.put("nextCursor", page.nextCursor());
              } else {
                payload.put("status", "not_found");
              }
              publish(
                  request.eventId(),
                  PushPermissionsContract.RESPONSE_READERS,
                  "channel-readers-response",
                  snapshot.generation(),
                  snapshot.revision(),
                  payload);
            });
  }

  private void membership(Message message) {
    Request<Membership> request =
        parse(
            () -> {
              var parsed = json.readValue(message.getBody(), MEMBERSHIPS);
              parsed.requireType("user-servers-membership-request");
              new Username(parsed.payload().username());
              return parsed;
            });
    if (request == null) return;
    var username = new Username(request.payload().username());
    query(() -> snapshots.memberships(request.generation(), request.eventId(), username))
        .ifPresent(
            snapshot ->
                publish(
                    request.eventId(),
                    PushPermissionsContract.RESPONSE_MEMBERSHIP,
                    "user-servers-membership-response",
                    snapshot.generation(),
                    snapshot.revision(),
                    Map.of(
                        "username",
                        username.value(),
                        "status",
                        "resolved",
                        "serverIds",
                        snapshot.data())));
  }

  private void publish(
      UUID request,
      String key,
      String type,
      long generation,
      long revision,
      Map<String, Object> payload) {
    UUID id = UUID.randomUUID();
    var correlation = new CorrelationData(id.toString());
    try {
      rabbit.convertAndSend(
          events.exchange(),
          key,
          json.writeValueAsString(
              Map.of(
                  "eventId",
                  id,
                  "source",
                  "server",
                  "type",
                  type,
                  "version",
                  2,
                  "generation",
                  generation,
                  "revision",
                  revision,
                  "correlationId",
                  request,
                  "payload",
                  payload)),
          message -> {
            message.getMessageProperties().setContentType("application/json");
            message.getMessageProperties().setMessageId(id.toString());
            return message;
          },
          correlation);
      if (!correlation.getFuture().get(2, TimeUnit.SECONDS).ack()
          || correlation.getReturned() != null) {
        throw new ImmediateRequeueAmqpException("Snapshot response was not routed");
      }
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new ImmediateRequeueAmqpException("Snapshot response interrupted", failure);
    } catch (ExecutionException
        | TimeoutException
        | org.springframework.amqp.AmqpException failure) {
      throw new ImmediateRequeueAmqpException("Snapshot response could not be confirmed", failure);
    }
  }

  private <T> T parse(Supplier<T> input) {
    try {
      return input.get();
    } catch (RuntimeException invalid) {
      log.warn("push.permissions.snapshot_discarded");
      return null;
    }
  }

  private <T> T query(Supplier<T> input) {
    try {
      return input.get();
    } catch (org.springframework.dao.DataAccessException failure) {
      throw new ImmediateRequeueAmqpException("Snapshot was unavailable", failure);
    }
  }
}
