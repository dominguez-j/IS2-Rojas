package com.discordia.voice.domain.model;

/** Resultado de la política de contacto de User Service para una llamada privada. */
public record ContactPolicy(boolean recipientExists, boolean blocked) {}
