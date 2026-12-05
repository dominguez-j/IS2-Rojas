package com.discordia.server.adapter.in.web.controller.report;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerReportController;
import com.discordia.server.adapter.in.web.dto.report.ServerReportResponse;
import com.discordia.server.adapter.in.web.mapper.ServerReportResponseMapper;
import com.discordia.server.application.service.ServerReportApplicationService;
import com.discordia.server.domain.exception.report.ReportAlreadyPendingException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerReportController.class)
class ServerReportControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerReportApplicationService reportService;

  @MockitoBean private ServerReportResponseMapper reportMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000b00");
  private static final String REQUESTER = "mateo";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final String BASE = "/api/v1/servers/" + SERVER_ID + "/reports";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldCreateAReport() throws Exception {
    ServerReport domain =
        ServerReport.create(
            SERVER_ID, REQUESTER, ReportTargetType.MESSAGE, "m1", "Spam", "lucia: spam", NOW);
    ServerReportResponse dto =
        new ServerReportResponse(
            7L, REQUESTER, "message", "m1", "Spam", "lucia: spam", "pending", NOW);

    when(reportService.createReport(
            eq(SERVER_ID),
            eq(ReportTargetType.MESSAGE),
            eq("m1"),
            eq("Spam"),
            eq("lucia: spam"),
            eq(REQUESTER)))
        .thenReturn(domain);
    when(reportMapper.toResponse(domain)).thenReturn(dto);

    mockMvc
        .perform(
            post(BASE)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"targetType\":\"message\",\"targetRef\":\"m1\",\"reason\":\"Spam\","
                        + "\"context\":\"lucia: spam\"}"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/reports/7")))
        .andExpect(jsonPath("$.reportId").value(7))
        .andExpect(jsonPath("$.status").value("pending"));
  }

  @Test
  void shouldListPendingReportsByDefault() throws Exception {
    ServerReport domain =
        ServerReport.create(
            SERVER_ID, REQUESTER, ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    when(reportService.listReports(SERVER_ID, ReportStatus.PENDING, REQUESTER))
        .thenReturn(List.of(domain));
    when(reportMapper.toResponse(domain))
        .thenReturn(
            new ServerReportResponse(7L, REQUESTER, "message", "m1", "Spam", null, "pending", NOW));

    mockMvc
        .perform(get(BASE).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].targetRef").value("m1"));
  }

  @Test
  void shouldResolveAReport() throws Exception {
    ServerReport domain =
        ServerReport.create(
            SERVER_ID, REQUESTER, ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    ServerReport resolved = domain.withStatus(ReportStatus.RESOLVED);
    when(reportService.resolveReport(SERVER_ID, 7L, ReportStatus.RESOLVED, REQUESTER))
        .thenReturn(resolved);
    when(reportMapper.toResponse(resolved))
        .thenReturn(
            new ServerReportResponse(
                7L, REQUESTER, "message", "m1", "Spam", null, "resolved", NOW));

    mockMvc
        .perform(
            patch(BASE + "/7")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"resolved\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("resolved"));
  }

  @Test
  void shouldReturn409ForADuplicatePendingReport() throws Exception {
    doThrow(new ReportAlreadyPendingException("already pending"))
        .when(reportService)
        .createReport(
            eq(SERVER_ID),
            eq(ReportTargetType.MESSAGE),
            eq("m1"),
            eq("Spam"),
            eq(null),
            eq(REQUESTER));

    mockMvc
        .perform(
            post(BASE)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"message\",\"targetRef\":\"m1\",\"reason\":\"Spam\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturn403ForAMemberWithoutManageReports() throws Exception {
    doThrow(new ServerAccessDeniedException("manage_reports"))
        .when(reportService)
        .listReports(SERVER_ID, ReportStatus.PENDING, REQUESTER);

    mockMvc.perform(get(BASE).principal(PRINCIPAL)).andExpect(status().isForbidden());
  }
}
