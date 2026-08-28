package com.fiuba.chat.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiuba.chat.message.dto.SendOrEditMessageEvent;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ChannelWebSocketConnectionTest extends AbstractWebSocketIntegrationTest {

    @Test
    void connect_ExistingChannel_ConnectionEstablished() throws Exception {
        TestWebSocketClientHandler client1 = connectTo(channelId);
        assertThat(client1.session.isOpen()).isTrue();
    }

    @Test
    void connect_NonExistentChannel_ClosesWithPolicyViolation() throws Exception {
        long nonExistentChannelId = 999_999L;
        TestWebSocketClientHandler handler = connectTo(nonExistentChannelId);

        long deadline = System.currentTimeMillis() + TIMEOUT_SECONDS * 1000;
        while (handler.closeStatus == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }

        assertThat(handler.closeStatus).isNotNull();
        assertThat(handler.closeStatus.getCode()).isEqualTo(1008);
    }

    @Test
    void connect_WithExistingMessages_ReceivesHistoryInChronologicalOrder() throws Exception {
        SendOrEditMessageEvent msg1 = new SendOrEditMessageEvent(null, 1L, "primer mensaje previo");
        SendOrEditMessageEvent msg2 =
                new SendOrEditMessageEvent(null, 2L, "segundo mensaje previo");
        messageService.handleSendOrEditMessage(channelId, msg1);
        messageService.handleSendOrEditMessage(channelId, msg2);

        TestWebSocketClientHandler client = connectTo(channelId);

        String firstReceived = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(firstReceived).isNotNull();
        JsonNode jsonMsg1 = parse(firstReceived);
        assertThat(jsonMsg1.get("content").asText()).isEqualTo("primer mensaje previo");
        assertThat(jsonMsg1.get("authorId").asLong()).isEqualTo(1L);

        String secondReceived = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(secondReceived).isNotNull();
        JsonNode jsonMsg2 = parse(secondReceived);
        assertThat(jsonMsg2.get("content").asText()).isEqualTo("segundo mensaje previo");
        assertThat(jsonMsg2.get("authorId").asLong()).isEqualTo(2L);
    }
}
