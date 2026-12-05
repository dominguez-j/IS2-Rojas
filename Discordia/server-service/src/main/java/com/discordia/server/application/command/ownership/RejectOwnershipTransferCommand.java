package com.discordia.server.application.command.ownership;

import java.util.UUID;

public record RejectOwnershipTransferCommand(UUID transferId, String username) {}
