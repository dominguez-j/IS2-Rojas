package com.discordia.user.application.result;

import com.discordia.user.domain.model.User;
import java.util.List;

public record AdminUserPage(
    List<User> content, int page, int size, long totalElements, int totalPages) {}
