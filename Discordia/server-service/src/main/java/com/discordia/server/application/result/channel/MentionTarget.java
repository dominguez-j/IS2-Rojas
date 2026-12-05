package com.discordia.server.application.result.channel;

import java.util.List;

/**
 * Miembro que puede ser mencionado en un canal, con los nombres de sus roles vigentes.
 *
 * <p>El rol {@code @everyone} no se incluye: no es un destino de mención, porque para eso existe la
 * mención global del canal.
 */
public record MentionTarget(String username, List<String> roles) {}
