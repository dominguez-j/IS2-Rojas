package com.fiuba.chat.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiuba.chat.channel.ChannelService;
import com.fiuba.chat.channel.dto.ChannelResponse;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.message.MessageService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractWebSocketIntegrationTest {

    protected static final long TIMEOUT_SECONDS = 5;

    @LocalServerPort protected int port;

    @Autowired protected ChannelService channelService;

    @Autowired protected MessageService messageService;

    @Autowired protected ObjectMapper objectMapper;

    protected final StandardWebSocketClient client = new StandardWebSocketClient();
    protected final List<WebSocketSession> openSessions = new ArrayList<>();
    protected Long channelId;

    @BeforeEach
    void setUp() {
        ChannelResponse channel =
                channelService.createChannel(
                        new CreateChannelRequest("ws-test-" + System.nanoTime()));
        channelId = channel.getId();
    }

    @AfterEach
    void tearDown() {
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

    protected TestWebSocketClientHandler connectTo(Long channelId) throws Exception {
        TestWebSocketClientHandler handler = new TestWebSocketClientHandler();
        WebSocketSession session =
                client.execute(handler, "ws://localhost:" + port + "/channels/" + channelId + "/ws")
                        .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        openSessions.add(session);
        return handler;
    }

    protected JsonNode parse(String json) throws Exception {
        return objectMapper.readTree(json);
    }
}
