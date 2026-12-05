package com.discordia.server.application.command.channel;

import com.discordia.server.domain.model.Channel.ChannelType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateChannelCommand(
    @NotNull UUID serverId,
    UUID categoryId,
    @NotBlank @Size(min = 1, max = 30, message = "Channel name must be between 1 and 30 characters")
        String name,
    @NotNull ChannelType type) {}
