package com.discordia.user.application.query.getuser;

import com.discordia.user.domain.model.valueObject.Username;

public record GetUserQuery(Username username, Username requesterUsername) {}
