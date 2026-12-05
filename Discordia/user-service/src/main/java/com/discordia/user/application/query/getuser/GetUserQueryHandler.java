package com.discordia.user.application.query.getuser;

import com.discordia.user.domain.model.User;

public interface GetUserQueryHandler {

  User handle(GetUserQuery query);
}
