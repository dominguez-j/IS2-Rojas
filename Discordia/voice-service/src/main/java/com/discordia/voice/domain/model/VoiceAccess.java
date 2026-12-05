package com.discordia.voice.domain.model;

/** Dónde conectarse (URL de LiveKit) y con qué token para entrar a una sala. */
public record VoiceAccess(String url, String token) {}
