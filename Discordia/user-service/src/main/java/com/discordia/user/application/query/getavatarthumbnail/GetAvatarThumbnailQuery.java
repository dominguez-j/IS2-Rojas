package com.discordia.user.application.query.getavatarthumbnail;

import com.discordia.user.domain.model.valueObject.Username;

public record GetAvatarThumbnailQuery(String username, Username requesterUsername) {}
