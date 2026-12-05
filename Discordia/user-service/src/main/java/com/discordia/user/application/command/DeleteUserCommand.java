package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

public record DeleteUserCommand(Username username, Username deletedBy) {}
