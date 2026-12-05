package com.discordia.voice.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.discordia.voice.domain.exception.NotServerMemberException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ServerServiceClientTest {

  private static final UUID SERVER = UUID.randomUUID();
  private static final UUID LOBBY = UUID.randomUUID();

  private final RestClient.Builder builder = RestClient.builder().baseUrl("http://servers");
  private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  private final ServerServiceClient client = new ServerServiceClient(builder.build());

  @Test
  void returnsOnlyVoiceChannelsForwardingTheUserToken() {
    server
        .expect(requestTo("http://servers/api/v1/servers/"))
        .andExpect(header("Authorization", "Bearer jwt"))
        .andRespond(json("[{\"serverId\":\"" + SERVER + "\",\"name\":\"Devs\"}]"));
    server
        .expect(requestTo("http://servers/api/v1/servers/" + SERVER + "/channels"))
        .andExpect(header("Authorization", "Bearer jwt"))
        .andRespond(
            json(
                "[{\"channelId\":\""
                    + UUID.randomUUID()
                    + "\",\"type\":\"TEXT\"},{\"channelId\":\""
                    + LOBBY
                    + "\",\"type\":\"VOICE\"}]"));

    assertThat(client.voiceChannelIds(SERVER, "jwt")).containsExactly(LOBBY);
    server.verify();
  }

  @Test
  void rejectsUsersThatAreNotMembers() {
    server
        .expect(requestTo("http://servers/api/v1/servers/"))
        .andRespond(json("[{\"serverId\":\"" + UUID.randomUUID() + "\"}]"));

    assertThatThrownBy(() -> client.voiceChannelIds(SERVER, "jwt"))
        .isInstanceOf(NotServerMemberException.class);
  }

  @Test
  void serverServiceErrorsAreReportedAsUpstreamUnavailable() {
    server
        .expect(requestTo("http://servers/api/v1/servers/"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    assertThatThrownBy(() -> client.voiceChannelIds(SERVER, "jwt"))
        .isInstanceOf(UpstreamUnavailableException.class);
  }

  private static org.springframework.test.web.client.ResponseCreator json(String body) {
    return withSuccess(body, MediaType.APPLICATION_JSON);
  }
}
