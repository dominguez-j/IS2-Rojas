package com.fiuba.chat.channel.exception;

public class DuplicateChannelException extends RuntimeException {
    public DuplicateChannelException(String message) {
        super(message);
    }
}
