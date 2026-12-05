package com.discordia.server.application.result.invitation;

import com.discordia.server.domain.model.ServerInvitation;

/**
 * Invitación recién emitida junto con su token en claro. El token solo existe en este resultado: la
 * base guarda únicamente su hash, así que no se puede volver a recuperar.
 */
public record GeneratedServerInvitation(String token, ServerInvitation invitation) {}
