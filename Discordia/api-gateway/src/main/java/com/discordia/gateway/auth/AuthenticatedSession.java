package com.discordia.gateway.auth;

import java.util.UUID;

public record AuthenticatedSession(VerifiedUser user, UUID sessionId) {}
