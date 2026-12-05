package com.discordia.server.adapter.in.web.dto.server;

import java.util.List;

public record AdminServerPageResponse(
    List<AdminServerResponse> content, int page, int size, long totalElements, int totalPages) {}
