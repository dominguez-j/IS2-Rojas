package com.discordia.server.adapter.in.messaging;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import com.discordia.server.adapter.messaging.contract.UserServersMembershipRequest;
import com.discordia.server.application.port.in.server.ResolveUserServersMembershipUseCase;
import com.discordia.server.application.port.out.UserServersMembershipResponsePublisher;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class UserServersMembershipRequestListener {
  private static final Logger LOG =
      LoggerFactory.getLogger(UserServersMembershipRequestListener.class);
  private final ObjectMapper json;
  private final ResolveUserServersMembershipUseCase query;
  private final UserServersMembershipResponsePublisher publisher;

  @RabbitListener(
      queues = "${server-membership.queue:server.membership.user-servers.v1}",
      containerFactory = "serverMembershipListenerFactory",
      autoStartup = "${server-membership.listener-enabled:true}")
  public void onRequest(Message message) {
    UserServersMembershipRequest request;
    try {
      if (!ServerMembershipContract.REQUEST_ROUTING_KEY.equals(
          message.getMessageProperties().getReceivedRoutingKey()))
        throw new IllegalArgumentException("Unexpected routing key");
      request = json.readValue(message.getBody(), UserServersMembershipRequest.class);
      if (request == null) throw new IllegalArgumentException("Missing request");
    } catch (RuntimeException invalid) {
      LOG.warn("Discarding invalid user servers membership request");
      return;
    }

    var command = request.toQuery();
    UserServersMembershipResult result;
    try {
      result = query.execute(command);
    } catch (RuntimeException failure) {
      LOG.warn("User servers membership lookup failed requestId={}", request.eventId());
      result = new UserServersMembershipResult.Failed(command.username(), command.context());
    }
    try {
      publisher.publish(request.eventId(), result);
    } catch (RuntimeException failure) {
      LOG.warn("Discarding failed membership response requestId={}", request.eventId());
    }
  }
}
