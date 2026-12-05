package com.discordia.user.application.command.updateavatarcolor;

import com.discordia.user.domain.model.valueObject.Username;

public record UpdateAvatarColorCommand(String username, Username requesterUsername, String color) {}
