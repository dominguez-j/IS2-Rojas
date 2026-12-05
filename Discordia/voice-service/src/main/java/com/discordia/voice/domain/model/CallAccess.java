package com.discordia.voice.domain.model;

/** Llamada y el acceso a su sala de LiveKit para el usuario que la inicia o la contesta. */
public record CallAccess(PrivateCall call, VoiceAccess access) {}
