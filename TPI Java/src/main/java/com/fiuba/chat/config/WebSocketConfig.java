package com.fiuba.chat.config;

import com.fiuba.chat.websocket.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private final ChannelWebSocketHandler channelWebSocketHandler;
    private final ChannelIdHandshakeInterceptor channelIdHandshakeInterceptor;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(channelWebSocketHandler, "/channels/{channelId}/ws")
                .addInterceptors(channelIdHandshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }
}
