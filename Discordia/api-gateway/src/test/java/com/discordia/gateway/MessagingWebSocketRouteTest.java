package com.discordia.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class MessagingWebSocketRouteTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
  }

  @LocalServerPort private int port;

  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;

  @MockitoBean private ReactiveStringRedisTemplate redis;

  @Autowired private RouteDefinitionLocator routeDefinitionLocator;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void messagingWebSocketRouteUsesTheWebSocketScheme() {
    List<RouteDefinition> routes =
        routeDefinitionLocator.getRouteDefinitions().collectList().block();

    assertThat(routes)
        .filteredOn(route -> "messaging-websocket".equals(route.getId()))
        .singleElement()
        .satisfies(route -> assertThat(route.getUri().getScheme()).isEqualTo("ws"));
  }

  @Test
  void websocketHandshakeWithoutTokenIsRejected() throws Exception {
    var response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/ws"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(401);
  }
}
