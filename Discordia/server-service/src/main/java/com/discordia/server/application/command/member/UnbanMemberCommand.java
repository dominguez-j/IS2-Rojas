package com.discordia.server.application.command.member;

import java.util.UUID;

/** Levantamiento de un ban: habilita de nuevo el ingreso por invitación. */
public record UnbanMemberCommand(UUID serverId, String memberUsername) {}
