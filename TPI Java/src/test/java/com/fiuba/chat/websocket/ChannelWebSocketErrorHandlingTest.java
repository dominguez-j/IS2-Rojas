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

        assertThat(author.receivedMessages.poll(150, TimeUnit.MILLISECONDS)).isNull();
        assertThat(otherClient.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithNullCharacter_ReturnsErrorFrameAndKeepsConnectionOpen() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"hola\\u0000mundo\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithNumericContent_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": 12345}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithDecimalAuthorId_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": 1.5, \"content\": \"hola\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithNegativeOrZeroAuthorId_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": -5, \"content\": \"hola\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithAuthorIdOverflow_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(
                new TextMessage("{\"authorId\": 3000000000, \"content\": \"hola\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_WithBooleanOrFloatContent_ReturnsErrorFrame() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": true}"));
        String errorBool = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorBool).isNotNull();
        assertThat(parse(errorBool).has("error")).isTrue();

        client.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": 12.34}"));
        String errorFloat = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorFloat).isNotNull();
        assertThat(parse(errorFloat).has("error")).isTrue();

        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void sendEvent_SurvivesHostileFrameSequence() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        String[] hostileFrames = {
            "null",
            "12345",
            "\"raw string\"",
            "[]",
            "{\"authorId\": \"not_a_number\", \"content\": \"test\"}",
            "{\"authorId\": 1, \"content\": null}",
            "{\"id\": -1, \"authorId\": 1, \"content\": \"test\"}"
        };

        for (String frame : hostileFrames) {
            client.session.sendMessage(new TextMessage(frame));
            String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(errorJson).isNotNull();
            assertThat(parse(errorJson).has("error")).isTrue();
            assertThat(client.session.isOpen()).isTrue();
        }
    }
}
