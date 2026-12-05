package com.discordia.server.adapter.in.web.dto.report;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Grupo de reportes agrupados por target (usuario o mensaje). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServerReportGroupResponse(
    String targetType,
    String targetRef,
    int pendingCount,
    int historicalCount,
    List<ServerReportResponse> recentReports) {}
