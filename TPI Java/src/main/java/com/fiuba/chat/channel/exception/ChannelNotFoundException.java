package com.fiuba.chat.channel.exception;

public class ChannelNotFoundException extends RuntimeException {

    public ChannelNotFoundException(Long channelId) {
        super(String.format("Channel with id %d not found", channelId));
    }
}
