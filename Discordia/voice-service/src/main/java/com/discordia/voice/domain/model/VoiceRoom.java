package com.discordia.voice.domain.model;

import java.util.Optional;
import java.util.UUID;

/** Cada canal de voz es una sala de LiveKit, identificada por servidor y canal. */
public final class VoiceRoom {

  private static final String CALL_PREFIX = "dm:";

  private VoiceRoom() {}

  public static String nameFor(UUID serverId, UUID channelId) {
    return serverId + ":" + channelId;
  }

  /** Cada llamada privada usa la sala de su conversación directa. */
  public static String nameForCall(UUID conversationId) {
    return CALL_PREFIX + conversationId;
  }

  /**
   * Canal al que pertenece una sala, si es la de un canal de voz. Las salas de llamadas privadas y
   * los nombres que no siguen el formato no tienen canal.
   */
  public static Optional<VoiceChannelRef> channelOf(String roomName) {
    if (roomName == null || roomName.startsWith(CALL_PREFIX)) {
      return Optional.empty();
    }
    String[] parts = roomName.split(":", -1);
    if (parts.length != 2) {
      return Optional.empty();
    }
    try {
      return Optional.of(new VoiceChannelRef(UUID.fromString(parts[0]), UUID.fromString(parts[1])));
    } catch (IllegalArgumentException invalid) {
      return Optional.empty();
    }
  }

  /** Canal de voz de un servidor. */
  public record VoiceChannelRef(UUID serverId, UUID channelId) {}
}
