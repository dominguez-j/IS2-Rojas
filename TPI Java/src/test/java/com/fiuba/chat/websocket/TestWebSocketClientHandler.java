package com.fiuba.chat.websocket;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import org.jspecify.annotations.NonNull;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

public class TestWebSocketClientHandler extends TextWebSocketHandler {

    public final BlockingQueue<String> receivedMessages = new LinkedBlockingQueue<>();
    public final CountDownLatch closeLatch = new CountDownLatch(1);
    public final CountDownLatch connectLatch = new CountDownLatch(1);
    public volatile CloseStatus closeStatus;
    public volatile WebSocketSession session;

    @Override
    public void afterConnectionEstablished(@NonNull WebSocketSession session) {
        this.session = session;
        this.connectLatch.countDown();
    }

    @Override
    protected void handleTextMessage(@NonNull WebSocketSession session, TextMessage message) {
        receivedMessages.add(message.getPayload());
    }

    @Override
    public void afterConnectionClosed(
            @NonNull WebSocketSession session, @NonNull CloseStatus status) {
        this.closeStatus = status;
        this.closeLatch.countDown();
    }
}
