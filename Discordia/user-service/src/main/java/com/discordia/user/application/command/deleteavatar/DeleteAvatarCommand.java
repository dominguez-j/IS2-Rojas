package com.discordia.user.application.command.deleteavatar;

import com.discordia.user.domain.model.valueObject.Username;

public record DeleteAvatarCommand(String username, Username requesterUsername) {}
