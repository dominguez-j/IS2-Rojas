package com.discordia.server.domain.model;

import java.util.List;

/** Grupo de reportes agrupados por target (usuario o mensaje). */
public record ServerReportGroup(
    ReportTargetType targetType,
    String targetRef,
    int pendingCount,
    int historicalCount,
    List<ServerReport> recentReports) {}
