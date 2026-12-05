package com.discordia.voice.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.discordia.voice.domain.model.ContactPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class UserServiceContactPolicyClientTest {

  private final RestClient.Builder builder = RestClient.builder().baseUrl("http://users");
  private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  private final UserServiceContactPolicyClient client =
      new UserServiceContactPolicyClient(builder.build(), "secret");

  @Test
  void forwardsBothUsernamesAndTheInternalCredential() {
    server
        .expect(requestTo("http://users/internal/users/dm-policy?sender=alice&recipient=bob"))
        .andExpect(header("Authorization", "Internal secret"))
        .andRespond(
            withSuccess("{\"recipientExists\":true,\"blocked\":true}", MediaType.APPLICATION_JSON));

    ContactPolicy policy = client.check("alice", "bob");

    assertThat(policy.recipientExists()).isTrue();
    assertThat(policy.blocked()).isTrue();
    server.verify();
  }

  @Test
  void mapsErrorsToUpstreamUnavailable() {
    server
        .expect(requestTo("http://users/internal/users/dm-policy?sender=alice&recipient=bob"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    assertThatThrownBy(() -> client.check("alice", "bob"))
        .isInstanceOf(UpstreamUnavailableException.class);
  }
}
