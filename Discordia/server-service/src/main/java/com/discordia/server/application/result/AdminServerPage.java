package com.discordia.server.application.result;

import java.util.List;

public record AdminServerPage(
    List<AdminServerSummary> content, int page, int size, long totalElements, int totalPages) {}
