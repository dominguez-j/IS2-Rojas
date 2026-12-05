package com.discordia.server.application.command.ownership;

import java.util.UUID;

public record ListServerOwnershipTransfersCommand(UUID serverId, String requesterUsername) {}
