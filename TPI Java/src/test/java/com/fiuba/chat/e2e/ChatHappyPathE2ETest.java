package com.fiuba.chat.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiuba.chat.common.dto.ApiResponse;
import com.fiuba.chat.message.dto.MessageResponse;
import com.fiuba.chat.websocket.TestWebSocketClientHandler;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.socket.TextMessage;

class ChatHappyPathE2ETest extends AbstractE2ETest {

    @Test
    void fullChatFlowE2E() throws Exception {
        Long channelId = createChannel("e2e-channel");

        TestWebSocketClientHandler client1 = connectTo(channelId);
        assertThat(client1.session.isOpen()).isTrue();

        client1.session.sendMessage(
                new TextMessage("{\"authorId\": 10, \"content\": \"Mensaje inicial E2E\"}"));
        String msgReceived1 = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(msgReceived1).isNotNull();

        JsonNode createdNode = parse(msgReceived1);
        long messageId = createdNode.get("id").asLong();
        assertThat(createdNode.get("content").asText()).isEqualTo("Mensaje inicial E2E");
        assertThat(createdNode.get("authorId").asLong()).isEqualTo(10L);

        client1.session.sendMessage(
                new TextMessage(
                        "{\"id\": "
                                + messageId
                                + ", \"authorId\": 10, \"content\": \"Mensaje corregido E2E\"}"));
        String editedReceived = client1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(editedReceived).isNotNull();

        JsonNode editedNode = parse(editedReceived);
        assertThat(editedNode.get("id").asLong()).isEqualTo(messageId);
        assertThat(editedNode.get("content").asText()).isEqualTo("Mensaje corregido E2E");
        assertThat(editedNode.get("editedAt").isNull()).isFalse();

        TestWebSocketClientHandler client2 = connectTo(channelId);
        assertThat(client2.session.isOpen()).isTrue();

        String historyMsg = client2.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(historyMsg).isNotNull();

        JsonNode historyNode = parse(historyMsg);
        assertThat(historyNode.get("id").asLong()).isEqualTo(messageId);
        assertThat(historyNode.get("content").asText()).isEqualTo("Mensaje corregido E2E");
    }

    @Test
    void broadcastReachesAllClientsInSameChannel() throws Exception {
        Long channelId = createChannel("e2e-broadcast");
        TestWebSocketClientHandler sender = connectTo(channelId);
        TestWebSocketClientHandler listener1 = connectTo(channelId);
        TestWebSocketClientHandler listener2 = connectTo(channelId);

        sender.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"para todos\"}"));

        String bySender = sender.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        String byListener1 = listener1.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        String byListener2 = listener2.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(bySender).isNotNull();
        assertThat(byListener1).isNotNull();
        assertThat(byListener2).isNotNull();

        long id = parse(bySender).get("id").asLong();
        assertThat(parse(byListener1).get("id").asLong()).isEqualTo(id);
        assertThat(parse(byListener2).get("id").asLong()).isEqualTo(id);
    }

    @Test
    void restHistory_ReflectsWebSocketActivityInOrder() throws Exception {
        Long channelId = createChannel("e2e-history-order");
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": \"primero\"}"));
        client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        client.session.sendMessage(new TextMessage("{\"authorId\": 2, \"content\": \"segundo\"}"));
        client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        ResponseEntity<ApiResponse<List<MessageResponse>>> historyRes =
                restTemplate.exchange(
                        "/channels/" + channelId + "/messages",
                        HttpMethod.GET,
                        null,
                        new ParameterizedTypeReference<>() {});

        Assertions.assertNotNull(historyRes.getBody());
        List<MessageResponse> history = historyRes.getBody().getData();
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getContent()).isEqualTo("primero");
        assertThat(history.get(1).getContent()).isEqualTo("segundo");
    }

    @Test
    void editMessage_PreservesOriginalCreatedAtInRestAndWebSocket() throws Exception {
        Long channelId = createChannel("e2e-timestamp-invariance");
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(
                new TextMessage("{\"authorId\": 7, \"content\": \"version original\"}"));
        String createdWs = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(createdWs).isNotNull();

        JsonNode createdJson = parse(createdWs);
        long msgId = createdJson.get("id").asLong();
        String originalCreatedAtWs = createdJson.get("createdAt").asText();

        client.session.sendMessage(
                new TextMessage(
                        "{\"id\": "
                                + msgId
                                + ", \"authorId\": 7, \"content\": \"version editada\"}"));
        String editedWs = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(editedWs).isNotNull();

        JsonNode editedJson = parse(editedWs);
        String editedCreatedAtWs = editedJson.get("createdAt").asText();
        assertThat(editedCreatedAtWs).isEqualTo(originalCreatedAtWs);
        assertThat(editedJson.get("editedAt").isNull()).isFalse();

        ResponseEntity<ApiResponse<List<MessageResponse>>> historyRes =
                restTemplate.exchange(
                        "/channels/" + channelId + "/messages",
                        HttpMethod.GET,
                        null,
                        new ParameterizedTypeReference<>() {});

        assertThat(historyRes.getBody()).isNotNull();
        MessageResponse restMsg = historyRes.getBody().getData().getFirst();
        assertThat(restMsg.getId()).isEqualTo(msgId);
        assertThat(restMsg.getCreatedAt().toString()).isEqualTo(originalCreatedAtWs);
        assertThat(restMsg.getContent()).isEqualTo("version editada");
    }
}
