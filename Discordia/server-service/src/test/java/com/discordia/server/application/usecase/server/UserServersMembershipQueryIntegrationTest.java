package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.server.adapter.in.messaging.UserServersMembershipRequestListener;
import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import com.discordia.server.adapter.messaging.contract.UserServersMembershipRequest;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.UserServersMembershipResponsePublisher;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Transactional
class UserServersMembershipQueryIntegrationTest {
  @PersistenceContext private EntityManager entityManager;
  @Autowired private UserServersMembershipRequestListener listener;
  @Autowired private ObjectMapper json;
  @Autowired private ServerMemberRepositoryPort members;
  @MockitoBean private UserServersMembershipResponsePublisher publisher;

  @Test
  void selectsOnlyIdsOfActiveServersWithMembershipAndEchoesTheContext() {
    UUID joined = server("another-owner", false);
    UUID owned = server("mateo", false);
    UUID deleted = server("mateo", true);
    UUID unrelated = server("another-owner", false);
    membership(joined, "mateo");
    membership(owned, "mateo");
    membership(deleted, "mateo");
    membership(unrelated, "lucia");
    entityManager.flush();
    entityManager.clear();
    var request =
        new UserServersMembershipRequest(
            UUID.randomUUID(),
            "messaging",
            ServerMembershipContract.REQUEST_TYPE,
            1,
            new UserServersMembershipRequest.Payload("mateo", Map.of("notificationId", "test-id")));
    var properties = new MessageProperties();
    properties.setReceivedRoutingKey(ServerMembershipContract.REQUEST_ROUTING_KEY);

    listener.onRequest(new Message(json.writeValueAsBytes(request), properties));

    var result = ArgumentCaptor.forClass(UserServersMembershipResult.class);
    verify(publisher).publish(eq(request.eventId()), result.capture());
    assertThat(result.getValue())
        .isInstanceOfSatisfying(
            UserServersMembershipResult.Resolved.class,
            resolved -> assertThat(resolved.serverIds()).containsExactlyInAnyOrder(joined, owned));
    assertThat(result.getValue().context()).isEqualTo(request.payload().context());
  }

  @Test
  void returnsAnEmptyResolvedResultForAUserWithoutMemberships() {
    var request =
        new UserServersMembershipRequest(
            UUID.randomUUID(),
            "messaging",
            ServerMembershipContract.REQUEST_TYPE,
            1,
            new UserServersMembershipRequest.Payload("no-memberships", null));
    var properties = new MessageProperties();
    properties.setReceivedRoutingKey(ServerMembershipContract.REQUEST_ROUTING_KEY);

    listener.onRequest(new Message(json.writeValueAsBytes(request), properties));

    var result = ArgumentCaptor.forClass(UserServersMembershipResult.class);
    verify(publisher).publish(eq(request.eventId()), result.capture());
    assertThat(result.getValue())
        .isInstanceOfSatisfying(
            UserServersMembershipResult.Resolved.class,
            resolved -> assertThat(resolved.serverIds()).isEmpty());
  }

  @Test
  void pagesMembershipUsernamesByExclusiveCursorWithinOneServer() {
    UUID first = server("owner", false);
    UUID second = server("owner", false);
    membership(first, "carla");
    membership(first, "ana");
    membership(first, "bruno");
    membership(second, "brian");
    assertThat(members.findUsernamesAfter(first, null, 2)).containsExactly("ana", "bruno");
    assertThat(members.findUsernamesAfter(first, "bruno", 2)).containsExactly("carla");
    assertThat(members.findUsernamesAfter(first, "carla", 2)).isEmpty();
  }

  private UUID server(String owner, boolean deleted) {
    UUID id = UUID.randomUUID();
    entityManager
        .createNativeQuery(
            """
        insert into servers (server_id, name, owner_username, created_at, created_by,
                             updated_at, updated_by, deleted_at)
        values (:id, 'test server', :owner, :now, :owner, :now, :owner, :deleted)
        """)
        .setParameter("id", id)
        .setParameter("owner", owner)
        .setParameter("now", Instant.now())
        .setParameter("deleted", deleted ? Instant.now() : null)
        .executeUpdate();
    return id;
  }

  private void membership(UUID server, String username) {
    entityManager
        .createNativeQuery(
            "insert into server_members (server_id, username, joined_at) values (:server, :username, :now)")
        .setParameter("server", server)
        .setParameter("username", username)
        .setParameter("now", Instant.now())
        .executeUpdate();
  }
}
