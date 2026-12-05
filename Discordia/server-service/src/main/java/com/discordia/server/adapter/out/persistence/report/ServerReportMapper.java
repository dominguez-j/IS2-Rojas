package com.discordia.server.adapter.out.persistence.report;

import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/**
 * Traduce entre el modelo de dominio y la entidad JPA de reportes. El tipo y el estado se persisten
 * como su código y se reconstruyen con {@code fromCode}.
 */
@Mapper(componentModel = "spring")
public interface ServerReportMapper {

  @Mapping(target = "targetType", source = "targetType", qualifiedByName = "targetTypeCode")
  @Mapping(target = "status", source = "status", qualifiedByName = "statusCode")
  ServerReportEntity toEntity(ServerReport domain);

  @Mapping(target = "targetType", source = "targetType", qualifiedByName = "targetType")
  @Mapping(target = "status", source = "status", qualifiedByName = "status")
  ServerReport toDomain(ServerReportEntity entity);

  @Named("targetTypeCode")
  default String targetTypeCode(ReportTargetType type) {
    return type.code();
  }

  @Named("targetType")
  default ReportTargetType targetType(String code) {
    return ReportTargetType.fromCode(code);
  }

  @Named("statusCode")
  default String statusCode(ReportStatus status) {
    return status.code();
  }

  @Named("status")
  default ReportStatus status(String code) {
    return ReportStatus.fromCode(code);
  }
}
