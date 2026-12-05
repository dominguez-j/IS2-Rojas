package com.discordia.server.application.command.ownership;

import java.util.UUID;

public record RequestOwnershipTransferCommand(
    UUID serverId, String requesterUsername, String targetUsername) {}
