package com.fiuba.chat.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiuba.chat.channel.dto.ChannelResponse;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.common.dto.ApiResponse;
import com.fiuba.chat.websocket.TestWebSocketClientHandler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractE2ETest {

    protected static final long TIMEOUT_SECONDS = 5;
    protected static final MediaType PROBLEM_JSON =
            MediaType.parseMediaType("application/problem+json");

    @LocalServerPort protected int port;

    @Autowired protected TestRestTemplate restTemplate;

    @Autowired protected ObjectMapper objectMapper;

    protected final StandardWebSocketClient wsClient = new StandardWebSocketClient();
    protected final List<WebSocketSession> openSessions = new ArrayList<>();

    @AfterEach
    void closeOpenSessions() {
        for (WebSocketSession session : openSessions) {
            try {
                if (session.isOpen()) {
                    session.close();
                }
            } catch (Exception ignored) {
            }
        }
        openSessions.clear();
    }

    protected Long createChannel(String namePrefix) {
        CreateChannelRequest createReq =
                new CreateChannelRequest(namePrefix + "-" + System.nanoTime());
        ResponseEntity<ApiResponse<ChannelResponse>> response =
                restTemplate.exchange(
                        "/channels",
                        HttpMethod.POST,
                        new HttpEntity<>(createReq),
                        new ParameterizedTypeReference<>() {});

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().getData().getId();
    }

    protected TestWebSocketClientHandler connectTo(Long channelId) throws Exception {
        TestWebSocketClientHandler handler = new TestWebSocketClientHandler();
        WebSocketSession session =
                wsClient.execute(
                                handler,
                                "ws://localhost:" + port + "/channels/" + channelId + "/ws")
                        .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        openSessions.add(session);

        handler.connectLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        Thread.sleep(50);

        return handler;
    }

    protected JsonNode parse(String json) throws Exception {
        return objectMapper.readTree(json);
    }
}
