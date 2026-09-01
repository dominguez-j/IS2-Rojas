package com.fiuba.chat.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiuba.chat.channel.dto.ChannelResponse;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;

class ChannelWebSocketMessagingTest extends AbstractWebSocketIntegrationTest {

    @Test
    void sendEvent_WithoutId_CreatesMessageAndBroadcastsToSender() throws Exception {
        TestWebSocketClientHandler sender = connectTo(channelId);

        sender.session.sendMessage(
                new TextMessage("{\"authorId\": 3, \"content\": \"hola a todos!\"}"));

        String received = sender.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(received).isNotNull();

        JsonNode message = parse(received);
        assertThat(message.get("id").isNumber()).isTrue();
        assertThat(message.get("channelId").asLong()).isEqualTo(channelId);
        assertThat(message.get("authorId").asLong()).isEqualTo(3L);
        assertThat(message.get("content").asText()).isEqualTo("hola a todos!");
        assertThat(message.get("createdAt").isNull()).isFalse();
        assertThat(message.get("editedAt").isNull()).isTrue();
    }

    @Test
    void sendEvent_WithoutId_BroadcastsToAllClientsInChannel() throws Exception {
        TestWebSocketClientHandler sender = connectTo(channelId);
        TestWebSocketClientHandler otherClient = connectTo(channelId);

        sender.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"mensaje para todos\"}"));

        String receivedBySender = sender.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        String receivedByOther =
                otherClient.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(receivedBySender).isNotNull();
        assertThat(receivedByOther).isNotNull();
        assertThat(parse(receivedBySender).get("id")).isEqualTo(parse(receivedByOther).get("id"));
    }

    @Test
    void sendEvent_ClientInDifferentChannel_DoesNotReceiveBroadcast() throws Exception {
        ChannelResponse otherChannel =
                channelService.createChannel(
                        new CreateChannelRequest("other-channel-" + System.nanoTime()));

        TestWebSocketClientHandler sender = connectTo(channelId);
        TestWebSocketClientHandler clientInOtherChannel = connectTo(otherChannel.getId());

        sender.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"solo para este canal\"}"));

        assertThat(sender.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNotNull();
        assertThat(clientInOtherChannel.receivedMessages.poll(150, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void sendEvent_WithId_MatchingAuthor_EditsAndBroadcasts() throws Exception {
        TestWebSocketClientHandler client1 = connectTo(channelId);

        client1.session.sendMessage(
                new TextMessage("{\"authorId\": 3, \"content\": \"mensaje original\"}"));
        String createdJson = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        long messageId = parse(createdJson).get("id").asLong();

        client1.session.sendMessage(
                new TextMessage(
                        "{\"id\": "
                                + messageId
                                + ", \"authorId\": 3, \"content\": \"corrijo: buen día!\"}"));
        String editedJson = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(editedJson).isNotNull();

        JsonNode edited = parse(editedJson);
        assertThat(edited.get("id").asLong()).isEqualTo(messageId);
        assertThat(edited.get("content").asText()).isEqualTo("corrijo: buen día!");
        assertThat(edited.get("editedAt").isNull()).isFalse();
    }

    @Test
    void sendEvent_WithMaxAllowedCharactersMultiByte_BroadcastsSuccessfully() throws Exception {
        TestWebSocketClientHandler client = connectTo(channelId);

        String longContent = "ñ".repeat(2000);
        client.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"" + longContent + "\"}"));

        String received = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(parse(received).get("content").asText()).isEqualTo(longContent);
        assertThat(client.session.isOpen()).isTrue();
    }
}
