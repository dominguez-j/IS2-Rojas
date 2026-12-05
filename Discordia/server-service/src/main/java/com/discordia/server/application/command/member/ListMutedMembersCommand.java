package com.discordia.server.application.command.member;

import java.util.UUID;

/** Silencios vigentes de un servidor. */
public record ListMutedMembersCommand(UUID serverId) {}
