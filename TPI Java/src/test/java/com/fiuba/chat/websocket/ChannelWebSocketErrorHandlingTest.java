package com.fiuba.chat.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;

class ChannelWebSocketErrorHandlingTest extends AbstractWebSocketIntegrationTest {

    @Test
    void sendEvent_EmptyContent_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client1 = connectTo(channelId);

        client1.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": \"\"}"));

        String errorJson = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client1.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_NonExistentMessageId_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client1 = connectTo(channelId);

        client1.session.sendMessage(
                new TextMessage(
                        "{\"id\": 999999, \"authorId\": 1, \"content\": \"edito algo que no"
                                + " existe\"}"));

        String errorJson = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
    }

    @Test
    void sendEvent_WithId_DifferentAuthor_ReturnsErrorFrameOnly() throws Exception {
        TestWebSocketClientHandler author = connectTo(channelId);
        TestWebSocketClientHandler otherClient = connectTo(channelId);

        author.session.sendMessage(
                new TextMessage("{\"authorId\": 3, \"content\": \"mensaje original\"}"));
        String createdJson = author.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(createdJson).isNotNull();
        long messageId = parse(createdJson).get("id").asLong();

        String broadcastToOther =
                otherClient.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(broadcastToOther).isNotNull();
        otherClient.receivedMessages.clear();

        otherClient.session.sendMessage(
                new TextMessage(
                        "{\"id\": "
                                + messageId
                                + ", \"authorId\": 999, \"content\": \"intento ajeno\"}"));

        String errorJson = otherClient.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();

        assertThat(author.receivedMessages.poll(1, TimeUnit.SECONDS)).isNull();
        assertThat(otherClient.session.isOpen()).isTrue();
    }
}
