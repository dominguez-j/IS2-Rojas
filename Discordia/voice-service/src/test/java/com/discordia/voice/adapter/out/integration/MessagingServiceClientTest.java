package com.discordia.voice.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class MessagingServiceClientTest {

  private static final UUID CONVERSATION = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();

  private final RestClient.Builder builder = RestClient.builder().baseUrl("http://messaging");
  private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  private final MessagingServiceClient client = new MessagingServiceClient(builder.build());

  @Test
  void returnsTheOtherParticipantOfTheConversationForwardingTheUserToken() {
    server
        .expect(requestTo("http://messaging/api/v1/conversations"))
        .andExpect(header("Authorization", "Bearer jwt"))
        .andRespond(
            json(
                "{\"items\":["
                    + "{\"id\":\""
                    + OTHER
                    + "\",\"participantUsername\":\"ana\"},"
                    + "{\"id\":\""
                    + CONVERSATION
                    + "\",\"participantUsername\":\"bob\",\"lastMessage\":null}]}"));

    assertThat(client.peerOf(CONVERSATION, "jwt")).isEqualTo("bob");
    server.verify();
  }

  @Test
  void conversationOutOfTheUsersListIsNotFound() {
    server
        .expect(requestTo("http://messaging/api/v1/conversations"))
        .andRespond(
            json("{\"items\":[{\"id\":\"" + OTHER + "\",\"participantUsername\":\"ana\"}]}"));

    assertThatThrownBy(() -> client.peerOf(CONVERSATION, "jwt"))
        .isInstanceOf(ConversationNotFoundException.class);
  }

  @Test
  void messagingServiceErrorsAreReportedAsUpstreamUnavailable() {
    server
        .expect(requestTo("http://messaging/api/v1/conversations"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    assertThatThrownBy(() -> client.peerOf(CONVERSATION, "jwt"))
        .isInstanceOf(UpstreamUnavailableException.class);
  }

  private static ResponseCreator json(String body) {
    return withSuccess(body, MediaType.APPLICATION_JSON);
  }
}
