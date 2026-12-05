package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;

public record GetUsersByIdsCommand(List<Username> usernames) {}
