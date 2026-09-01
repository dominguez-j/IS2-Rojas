package com.fiuba.chat.websocket;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration
public class ChannelIdHandshakeInterceptor implements HandshakeInterceptor {

    public static final String CHANNEL_ID_ATTRIBUTE = "channelId";

    private static final Pattern CHANNEL_ID_PATTERN = Pattern.compile("/channels/(\\d+)/ws$");

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            @NonNull ServerHttpResponse response,
            @NonNull WebSocketHandler wsHandler,
            @NonNull Map<String, Object> attributes) {

        Matcher matcher = CHANNEL_ID_PATTERN.matcher(request.getURI().getPath());
        if (!matcher.find()) {
            return false;
        }

        attributes.put(CHANNEL_ID_ATTRIBUTE, Long.valueOf(matcher.group(1)));
        return true;
    }

    @Override
    public void afterHandshake(
            @NonNull ServerHttpRequest request,
            @NonNull ServerHttpResponse response,
            @NonNull WebSocketHandler wsHandler,
            Exception exception) {}
}
