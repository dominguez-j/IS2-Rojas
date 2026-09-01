package com.fiuba.chat.message.exception;

public class InvalidChannelIdException extends RuntimeException {

    public InvalidChannelIdException(String rawValue) {
        super("Invalid channel id: '" + rawValue + "'");
    }
}
