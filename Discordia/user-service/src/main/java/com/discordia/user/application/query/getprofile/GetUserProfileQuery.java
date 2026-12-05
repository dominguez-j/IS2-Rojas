package com.discordia.user.application.query.getprofile;

import com.discordia.user.domain.model.valueObject.Username;
import lombok.Builder;

@Builder
public record GetUserProfileQuery(String username, Username requesterUsername) {}
