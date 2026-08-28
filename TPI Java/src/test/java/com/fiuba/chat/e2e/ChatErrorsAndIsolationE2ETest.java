package com.fiuba.chat.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fiuba.chat.channel.dto.ChannelResponse;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.common.dto.ApiResponse;
import com.fiuba.chat.message.dto.MessageResponse;
import com.fiuba.chat.websocket.TestWebSocketClientHandler;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.socket.TextMessage;

class ChatErrorsAndIsolationE2ETest extends AbstractE2ETest {

    @Test
    void connectToNonExistentChannel_ClosesWithPolicyViolation() throws Exception {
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
    void sendEmptyContent_ReturnsErrorFrameAndPersistsNothing() throws Exception {
        Long channelId = createChannel("e2e-empty-content");
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(new TextMessage("{\"authorId\": 1, \"content\": \"\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
        assertThat(client.session.isOpen()).isTrue();

        ResponseEntity<ApiResponse<List<MessageResponse>>> historyRes =
                restTemplate.exchange(
                        "/channels/" + channelId + "/messages",
                        HttpMethod.GET,
                        null,
                        new ParameterizedTypeReference<>() {});
        assertThat(historyRes.getBody().getData()).isEmpty();
    }

    @Test
    void editWithWrongAuthor_ReturnsErrorFrameOnlyToSender() throws Exception {
        Long channelId = createChannel("e2e-wrong-author");
        TestWebSocketClientHandler author = connectTo(channelId);
        TestWebSocketClientHandler impostor = connectTo(channelId);

        author.session.sendMessage(
                new TextMessage("{\"authorId\": 5, \"content\": \"mensaje original\"}"));
        String createdJson = author.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        impostor.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        long messageId = parse(createdJson).get("id").asLong();

        impostor.receivedMessages.clear();
        author.receivedMessages.clear();

        impostor.session.sendMessage(
                new TextMessage(
                        "{\"id\": "
                                + messageId
                                + ", \"authorId\": 999, \"content\": \"intento ajeno\"}"));

        String errorJson = impostor.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();

        assertThat(author.receivedMessages.poll(1, TimeUnit.SECONDS)).isNull();
        assertThat(impostor.session.isOpen()).isTrue();
    }

    @Test
    void editNonExistentMessageId_ReturnsErrorFrame() throws Exception {
        Long channelId = createChannel("e2e-edit-missing");
        TestWebSocketClientHandler client = connectTo(channelId);

        client.session.sendMessage(
                new TextMessage(
                        "{\"id\": 999999, \"authorId\": 1, \"content\": \"esto no existe\"}"));

        String errorJson = client.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(errorJson).isNotNull();
        assertThat(parse(errorJson).has("error")).isTrue();
    }

    @Test
    void messagesAreIsolatedBetweenChannels() throws Exception {
        Long channelId = createChannel("e2e-isolation-a");
        Long otherChannelId = createChannel("e2e-isolation-b");

        TestWebSocketClientHandler sender = connectTo(channelId);
        TestWebSocketClientHandler clientInOtherChannel = connectTo(otherChannelId);

        sender.session.sendMessage(
                new TextMessage("{\"authorId\": 1, \"content\": \"solo para mi canal\"}"));

        assertThat(sender.receivedMessages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNotNull();
        assertThat(clientInOtherChannel.receivedMessages.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void getMessages_NonExistentChannel_Returns404ProblemJson() {
        long nonExistentChannelId = 999_999L;

        ResponseEntity<String> response =
                restTemplate.getForEntity(
                        "/channels/" + nonExistentChannelId + "/messages", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isEqualTo(PROBLEM_JSON);
    }

    @Test
    void createChannel_DuplicateName_Returns400ProblemJson() {
        String name = "e2e-duplicate-" + System.nanoTime();

        ResponseEntity<ApiResponse<ChannelResponse>> firstResponse =
                restTemplate.exchange(
                        "/channels",
                        HttpMethod.POST,
                        new HttpEntity<>(new CreateChannelRequest(name)),
                        new ParameterizedTypeReference<>() {});
        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> duplicateResponse =
                restTemplate.postForEntity(
                        "/channels", new CreateChannelRequest(name), String.class);

        assertThat(duplicateResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(duplicateResponse.getHeaders().getContentType()).isEqualTo(PROBLEM_JSON);
    }
}
