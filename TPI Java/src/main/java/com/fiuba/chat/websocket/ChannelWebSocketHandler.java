package com.fiuba.chat.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiuba.chat.channel.ChannelRepository;
import com.fiuba.chat.message.MessageService;
import com.fiuba.chat.message.dto.*;
import com.fiuba.chat.message.exception.*;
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
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        Long channelId = extractChannelId(session);

        if (channelId == null || !channelRepository.existsById(channelId)) {
            log.info("Rejecting WebSocket connection: channel {} does not exist", channelId);
            session.close(
                    CloseStatus.POLICY_VIOLATION.withReason(
                            "Channel " + channelId + " does not exist"));
            return;
        }

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        for (MessageResponse msg : history) {
            String payload = objectMapper.writeValueAsString(msg);
            sendSafely(session, new TextMessage(payload));
        }

        channelSessions.computeIfAbsent(channelId, id -> new CopyOnWriteArraySet<>()).add(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message)
            throws IOException {
        Long channelId = extractChannelId(session);

        SendOrEditMessageEvent event;
        try {
            event = objectMapper.readValue(message.getPayload(), SendOrEditMessageEvent.class);
        } catch (IOException e) {
            sendError(session, "Invalid message payload");
            return;
        }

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
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long channelId = extractChannelId(session);
        if (channelId == null) {
            return;
        }
        Set<WebSocketSession> sessions = channelSessions.get(channelId);
        if (sessions != null) {
            sessions.remove(session);
        }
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
        sendSafely(
                session,
                new TextMessage(objectMapper.writeValueAsString(new WsErrorFrame(errorMessage))));
    }

    private void sendSafely(WebSocketSession session, TextMessage message) throws IOException {
        if (!session.isOpen()) {
            return;
        }
        synchronized (session) {
            session.sendMessage(message);
        }
    }

    private Long extractChannelId(WebSocketSession session) {
        return (Long)
                session.getAttributes().get(ChannelIdHandshakeInterceptor.CHANNEL_ID_ATTRIBUTE);
    }

    private record WsErrorFrame(String error) {}
}
