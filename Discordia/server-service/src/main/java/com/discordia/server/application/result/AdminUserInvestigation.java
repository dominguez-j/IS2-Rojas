package com.discordia.server.application.result;

import java.util.List;

public record AdminUserInvestigation(
    String username,
    List<AdminUserServerMembership> servers,
    List<AdminInvestigationReport> reports) {}
