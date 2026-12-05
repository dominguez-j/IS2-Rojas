package com.discordia.user.application.query.getavatarattempt;

import com.discordia.user.domain.model.valueObject.Username;
import java.util.UUID;

public record GetAvatarAttemptQuery(String username, Username requesterUsername, UUID uploadId) {}
