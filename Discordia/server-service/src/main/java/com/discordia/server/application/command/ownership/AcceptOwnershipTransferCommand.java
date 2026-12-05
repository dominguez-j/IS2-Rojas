package com.discordia.server.application.command.ownership;

import java.util.UUID;

public record AcceptOwnershipTransferCommand(UUID transferId, String username) {}
