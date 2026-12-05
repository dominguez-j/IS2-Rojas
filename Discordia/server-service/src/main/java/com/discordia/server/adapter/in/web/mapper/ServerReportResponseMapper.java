package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.report.ServerReportResponse;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Traduce el modelo de dominio de reportes al DTO de la API. */
@Mapper(componentModel = "spring")
public interface ServerReportResponseMapper {

  @Mapping(target = "targetType", source = "targetType", qualifiedByName = "targetTypeCode")
  @Mapping(target = "status", source = "status", qualifiedByName = "statusCode")
  ServerReportResponse toResponse(ServerReport report);

  @Named("targetTypeCode")
  default String targetTypeCode(ReportTargetType type) {
    return type.code();
  }

  @Named("statusCode")
  default String statusCode(ReportStatus status) {
    return status.code();
  }
}
