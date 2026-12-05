package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.server.AdminInvestigationReportResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerInvestigationResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerPageResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminUserInvestigationResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminUserServerMembershipResponse;
import com.discordia.server.application.result.AdminInvestigationReport;
import com.discordia.server.application.result.AdminServerInvestigation;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminServerSummary;
import com.discordia.server.application.result.AdminUserInvestigation;
import com.discordia.server.application.result.AdminUserServerMembership;
import org.mapstruct.Mapper;

/**
 * Traduce los resultados de administración de servidores a los DTO del backoffice. El controller no
 * arma el cuerpo a mano: la página y su contenido se resuelven acá.
 */
@Mapper(componentModel = "spring")
public interface AdminServerResponseMapper {
  AdminServerResponse toResponse(AdminServerSummary summary);

  AdminServerPageResponse toPageResponse(AdminServerPage page);

  AdminUserInvestigationResponse toResponse(AdminUserInvestigation investigation);

  AdminServerInvestigationResponse toResponse(AdminServerInvestigation investigation);

  AdminUserServerMembershipResponse toResponse(AdminUserServerMembership membership);

  AdminInvestigationReportResponse toResponse(AdminInvestigationReport report);
}
