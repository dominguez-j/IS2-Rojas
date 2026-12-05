package com.discordia.server.application.command.icon;

import java.util.UUID;

/** Resultado de validación del servicio de imágenes para un intento de ícono. */
public record ApplyServerIconValidationCommand(
    UUID uploadId,
    boolean approved,
    String validatedObject,
    String contentType,
    long sizeBytes,
    String reason) {}
