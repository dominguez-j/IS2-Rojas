package com.discordia.server.application.command.invitation;

import java.util.UUID;

/**
 * Pedido de una invitación nueva. Un {@code maxAgeSeconds} nulo usa el vencimiento por defecto y 0
 * significa que no vence. Un {@code maxUses} nulo o 0 significa usos ilimitados.
 */
public record GenerateServerInvitationCommand(
    UUID serverId, String username, Long maxAgeSeconds, Integer maxUses) {}
