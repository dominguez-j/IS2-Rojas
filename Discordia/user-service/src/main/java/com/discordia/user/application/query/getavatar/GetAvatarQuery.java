package com.discordia.user.application.query.getavatar;

import com.discordia.user.domain.model.valueObject.Username;

public record GetAvatarQuery(String username, Username requesterUsername) {}
