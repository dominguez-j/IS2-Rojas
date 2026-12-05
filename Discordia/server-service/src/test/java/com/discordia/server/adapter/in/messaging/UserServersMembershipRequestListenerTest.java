package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import com.discordia.server.adapter.messaging.contract.UserServersMembershipRequest;
import com.discordia.server.application.command.server.UserServersMembershipQuery;
import com.discordia.server.application.port.in.server.ResolveUserServersMembershipUseCase;
import com.discordia.server.application.port.out.UserServersMembershipResponsePublisher;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class UserServersMembershipRequestListenerTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final ResolveUserServersMembershipUseCase query =
      mock(ResolveUserServersMembershipUseCase.class);
  private final UserServersMembershipResponsePublisher publisher =
      mock(UserServersMembershipResponsePublisher.class);
  private final UserServersMembershipRequestListener listener =
      new UserServersMembershipRequestListener(json, query, publisher);

  @Test
  void preservesCorrelationAndContextWhenTheLookupFails() {
    var request = request();
    when(query.execute(any())).thenThrow(new IllegalStateException("database unavailable"));

    listener.onRequest(message(json.writeValueAsBytes(request)));

    var result = ArgumentCaptor.forClass(UserServersMembershipResult.class);
    verify(publisher).publish(eq(request.eventId()), result.capture());
    assertThat(result.getValue()).isInstanceOf(UserServersMembershipResult.Failed.class);
    assertThat(result.getValue().username().value()).isEqualTo("mateo");
    assertThat(result.getValue().context()).isEqualTo(request.payload().context());
  }

  @Test
  void publishesTheQueryResultAndAllowsRepeatedRequests() {
    var request = request();
    var result =
        new UserServersMembershipResult.Resolved(
            request.toQuery().username(),
            java.util.List.of(UUID.randomUUID()),
            request.payload().context());
    when(query.execute(any())).thenReturn(result);

    listener.onRequest(message(json.writeValueAsBytes(request)));
    listener.onRequest(message(json.writeValueAsBytes(request)));

    var command = ArgumentCaptor.forClass(UserServersMembershipQuery.class);
    verify(query, times(2)).execute(command.capture());
    assertThat(command.getValue()).isEqualTo(request.toQuery());
    verify(publisher, times(2)).publish(request.eventId(), result);
  }

  @Test
  void discardsInvalidJsonNullBodyAndUnexpectedRoutes() {
    listener.onRequest(message("{".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    listener.onRequest(message("null".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    var wrongRoute = message(json.writeValueAsBytes(request()));
    wrongRoute.getMessageProperties().setReceivedRoutingKey("other.key");
    listener.onRequest(wrongRoute);

    verifyNoInteractions(query, publisher);
  }

  @Test
  void doesNotPropagateAPublicationFailureToTheBroker() {
    when(query.execute(any()))
        .thenReturn(new UserServersMembershipResult.Failed(request().toQuery().username(), null));
    doThrow(new IllegalStateException("unavailable")).when(publisher).publish(any(), any());

    assertThatCode(() -> listener.onRequest(message(json.writeValueAsBytes(request()))))
        .doesNotThrowAnyException();
  }

  private UserServersMembershipRequest request() {
    return new UserServersMembershipRequest(
        UUID.randomUUID(),
        "messaging",
        ServerMembershipContract.REQUEST_TYPE,
        1,
        new UserServersMembershipRequest.Payload(
            "mateo", Map.of("notificationId", UUID.randomUUID().toString())));
  }

  private Message message(byte[] body) {
    var properties = new MessageProperties();
    properties.setReceivedRoutingKey(ServerMembershipContract.REQUEST_ROUTING_KEY);
    return new Message(body, properties);
  }
}
