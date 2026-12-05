package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

public record UpdateUserCommand(
    Username username, String email, String password, Username updatedBy) {}
