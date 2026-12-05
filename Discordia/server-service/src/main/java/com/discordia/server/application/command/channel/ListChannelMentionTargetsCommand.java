package com.discordia.server.application.command.channel;

import java.util.UUID;

/**
 * Directorio de menciones de un canal para el usuario que va a escribir el mensaje.
 *
 * <p>El username identifica al autor: se usa para validar que vea el canal y para decidir si puede
 * usar {@code @everyone}.
 */
public record ListChannelMentionTargetsCommand(UUID channelId, String username) {}
