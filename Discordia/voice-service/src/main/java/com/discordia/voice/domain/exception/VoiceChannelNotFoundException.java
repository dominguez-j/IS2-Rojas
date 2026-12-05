package com.discordia.voice.domain.exception;

/** El canal no existe en el servidor o no es un canal de voz. */
public class VoiceChannelNotFoundException extends RuntimeException {

  public VoiceChannelNotFoundException(String message) {
    super(message);
  }
}
