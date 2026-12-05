package com.discordia.voice.domain.model;

/**
 * Quién está en un canal de voz y qué publica: micrófono, cámara y pantalla compartida. Ensordecido
 * lo informa el propio cliente, porque no cambia ninguna pista.
 */
public record VoiceParticipant(
    String username, boolean muted, boolean deafened, boolean camera, boolean screenSharing) {}
