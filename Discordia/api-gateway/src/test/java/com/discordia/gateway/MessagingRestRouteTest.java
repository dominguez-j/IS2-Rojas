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
class MessagingRestRouteTest {

  private static final String HISTORY_PATH =
      "/api/v1/channels/3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60/messages";
  private static final String CONVERSATIONS_PATH = "/api/v1/conversations";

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
  void messagingChannelsRouteTargetsTheMessagingServiceOverHttp() {
    List<RouteDefinition> routes =
        routeDefinitionLocator.getRouteDefinitions().collectList().block();

    assertThat(routes)
        .filteredOn(route -> "messaging-channels".equals(route.getId()))
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.getUri().getScheme()).isEqualTo("http");
              assertThat(route.getUri().getPort()).isEqualTo(18083);
              assertThat(route.getFilters())
                  .extracting(filter -> filter.getName())
                  .contains("RewritePath", "RequestRateLimiter");
            });
  }

  @Test
  void messagingConversationsRouteTargetsTheMessagingServiceOverHttp() {
    List<RouteDefinition> routes =
        routeDefinitionLocator.getRouteDefinitions().collectList().block();

    assertThat(routes)
        .filteredOn(route -> "messaging-conversations".equals(route.getId()))
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.getUri().getScheme()).isEqualTo("http");
              assertThat(route.getUri().getPort()).isEqualTo(18083);
              assertThat(route.getFilters())
                  .extracting(filter -> filter.getName())
                  .contains("RequestRateLimiter")
                  .doesNotContain("RewritePath");
            });
  }

  @Test
  void conversationsRequestWithoutTokenIsRejected() throws Exception {
    var response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + CONVERSATIONS_PATH))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void historyRequestWithoutTokenIsRejected() throws Exception {
    var response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + HISTORY_PATH))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(401);
  }
}
