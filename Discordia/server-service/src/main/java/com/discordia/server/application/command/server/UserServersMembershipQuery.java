package com.discordia.server.application.command.server;

import com.discordia.server.domain.model.Username;
import java.util.Map;
import java.util.UUID;

public record UserServersMembershipQuery(
    UUID requestId, String requester, Username username, Map<String, Object> context) {}
