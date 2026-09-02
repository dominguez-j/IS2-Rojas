package com.fiuba.chat.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiuba.chat.channel.ChannelRepository;
import com.fiuba.chat.message.MessageService;
import com.fiuba.chat.message.dto.MessageResponse;
import com.fiuba.chat.message.dto.SendOrEditMessageEvent;
import com.fiuba.chat.message.exception.MessageEventException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChannelWebSocketHandler extends TextWebSocketHandler {

    private final MessageService messageService;
    private final ChannelRepository channelRepository;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    private final Map<Long, Set<WebSocketSession>> channelSessions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(@NonNull WebSocketSession session) throws IOException {
        Long channelId = extractChannelId(session);

        if (channelId == null || !channelRepository.existsById(channelId)) {
            log.info("Rejecting WebSocket connection: channel {} does not exist", channelId);
            session.close(
                    CloseStatus.POLICY_VIOLATION.withReason(
                            "Channel " + channelId + " does not exist"));
            return;
        }

        channelSessions.computeIfAbsent(channelId, id -> new CopyOnWriteArraySet<>()).add(session);

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        for (MessageResponse msg : history) {
            String payload = objectMapper.writeValueAsString(msg);
            sendSafely(session, new TextMessage(payload));
        }
    }

    @Override
    protected void handleTextMessage(
            @NonNull WebSocketSession session, @NonNull TextMessage message) throws IOException {
        Long channelId = extractChannelId(session);

        JsonNode node;
        try {
            node = objectMapper.readTree(message.getPayload());
        } catch (Exception e) {
            sendError(session, "Invalid JSON payload");
            return;
        }

        if (node == null || !node.isObject()) {
            sendError(session, "Payload must be a JSON object");
            return;
        }

        JsonNode authorIdNode = node.get("authorId");
        if (authorIdNode == null
                || !authorIdNode.isIntegralNumber()
                || authorIdNode.asLong() <= 0
                || authorIdNode.asLong() > Integer.MAX_VALUE) {
            sendError(session, "authorId must be a positive integer within valid range");
            return;
        }

        JsonNode contentNode = node.get("content");
        if (contentNode == null || !contentNode.isTextual()) {
            sendError(session, "content must be a string");
            return;
        }

        String content = contentNode.asText();
        if (content.contains("\u0000")) {
            sendError(session, "Content contains invalid characters");
            return;
        }

        Long messageId = null;
        if (node.hasNonNull("id")) {
            JsonNode idNode = node.get("id");
            if (!idNode.isIntegralNumber() || idNode.asLong() <= 0) {
                sendError(session, "id must be a positive integer");
                return;
            }
            messageId = idNode.asLong();
        }

        SendOrEditMessageEvent event =
                SendOrEditMessageEvent.builder()
                        .id(messageId)
                        .authorId(authorIdNode.asLong())
                        .content(content)
                        .build();

        Set<ConstraintViolation<SendOrEditMessageEvent>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            String firstViolation =
                    violations.stream()
                            .map(ConstraintViolation::getMessage)
                            .min(Comparator.naturalOrder())
                            .orElse("Invalid message");
            sendError(session, firstViolation);
            return;
        }

        try {
            MessageResponse response = messageService.handleSendOrEditMessage(channelId, event);
            broadcast(channelId, response);
        } catch (MessageEventException e) {
            sendError(session, e.getMessage());
        } catch (Exception e) {
            log.error(
                    "Unexpected error handling WebSocket message for channel {}: {}",
                    channelId,
                    e.getMessage());
            sendError(session, "Could not process message");
        }
    }

    @Override
    public void afterConnectionClosed(
            @NonNull WebSocketSession session, @NonNull CloseStatus status) {
        Long channelId = extractChannelId(session);
        if (channelId == null) {
            return;
        }
        channelSessions.computeIfPresent(
                channelId,
                (id, sessions) -> {
                    sessions.remove(session);
                    return sessions.isEmpty() ? null : sessions;
                });
    }

    private void broadcast(Long channelId, MessageResponse response) throws IOException {
        Set<WebSocketSession> sessions = channelSessions.get(channelId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }

        TextMessage textMessage = new TextMessage(objectMapper.writeValueAsString(response));
        for (WebSocketSession s : sessions) {
            sendSafely(s, textMessage);
        }
    }

    private void sendError(WebSocketSession session, String errorMessage) throws IOException {
        if (!session.isOpen()) {
            return;
        }
        sendSafely(
                session,
                new TextMessage(objectMapper.writeValueAsString(new WsErrorFrame(errorMessage))));
    }

    private void sendSafely(WebSocketSession session, TextMessage message) {
        if (!session.isOpen()) {
            return;
        }
        synchronized (session) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(message);
                }
            } catch (IOException e) {
                log.warn(
                        "Failed to send WebSocket message to session {}: {}",
                        session.getId(),
                        e.getMessage());
            }
        }
    }

    private Long extractChannelId(WebSocketSession session) {
        return (Long)
                session.getAttributes().get(ChannelIdHandshakeInterceptor.CHANNEL_ID_ATTRIBUTE);
    }

    private record WsErrorFrame(String error) {}
}
