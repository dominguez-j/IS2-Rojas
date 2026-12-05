package com.discordia.server.adapter.in.web.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.dto.server.AdminServerInvestigationResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerPageResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminUserInvestigationResponse;
import com.discordia.server.adapter.in.web.mapper.AdminServerResponseMapper;
import com.discordia.server.application.result.AdminServerInvestigation;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminServerSummary;
import com.discordia.server.application.result.AdminUserInvestigation;
import com.discordia.server.application.service.AdminServerService;
import com.discordia.server.security.InternalServiceAuthenticationFilter;
import com.discordia.server.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminServerController.class)
@Import({SecurityConfig.class, InternalServiceAuthenticationFilter.class})
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class AdminServerControllerTest {
  @Autowired private MockMvc mockMvc;

  @MockitoBean private AdminServerService adminServerService;
  @MockitoBean private AdminServerResponseMapper responseMapper;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void staffCanSearchServers() throws Exception {
    var summary =
        new AdminServerSummary(
            UUID.randomUUID(), "Facultad IS2", "owner", 42, Instant.parse("2026-09-01T12:00:00Z"));
    var response =
        new AdminServerResponse(
            summary.serverId(),
            summary.name(),
            summary.ownerUsername(),
            summary.memberCount(),
            summary.createdAt());
    when(adminServerService.search("IS2", 0, 20))
        .thenReturn(new AdminServerPage(List.of(summary), 0, 20, 1, 1));
    when(responseMapper.toPageResponse(any()))
        .thenReturn(new AdminServerPageResponse(List.of(response), 0, 20, 1, 1));

    mockMvc
        .perform(
            get("/api/v1/admin/servers")
                .with(user("operator").roles("STAFF"))
                .param("query", "IS2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].name").value("Facultad IS2"))
        .andExpect(jsonPath("$.content[0].memberCount").value(42));
  }

  @Test
  void nonStaffCannotSearchServers() throws Exception {
    mockMvc
        .perform(get("/api/v1/admin/servers").with(user("operator").roles("USER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void staffCanOpenServerInvestigation() throws Exception {
    UUID serverId = UUID.randomUUID();
    var investigation =
        new AdminServerInvestigation(
            serverId,
            "Facultad IS2",
            "Comunidad",
            "owner",
            42,
            Instant.parse("2026-09-01T12:00:00Z"),
            List.of(),
            List.of());
    when(adminServerService.investigateServer(serverId)).thenReturn(investigation);
    when(responseMapper.toResponse(investigation))
        .thenReturn(
            new AdminServerInvestigationResponse(
                serverId,
                "Facultad IS2",
                "Comunidad",
                "owner",
                42,
                Instant.parse("2026-09-01T12:00:00Z"),
                List.of(),
                List.of()));

    mockMvc
        .perform(
            get("/api/v1/admin/servers/{serverId}/investigation", serverId)
                .with(user("operator").roles("STAFF")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Facultad IS2"))
        .andExpect(jsonPath("$.memberCount").value(42));
  }

  @Test
  void staffCanOpenUserServerContext() throws Exception {
    var investigation = new AdminUserInvestigation("member", List.of(), List.of());
    when(adminServerService.investigateUser("member")).thenReturn(investigation);
    when(responseMapper.toResponse(investigation))
        .thenReturn(new AdminUserInvestigationResponse("member", List.of(), List.of()));

    mockMvc
        .perform(
            get("/api/v1/admin/servers/investigations/users/member")
                .with(user("operator").roles("STAFF")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("member"));
  }

  @Test
  void nonStaffCannotOpenInvestigations() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/servers/{serverId}/investigation", UUID.randomUUID())
                .with(user("member").roles("USER")))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            get("/api/v1/admin/servers/investigations/users/member")
                .with(user("member").roles("USER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void staffCanDeleteAnyServerPermanently() throws Exception {
    UUID serverId = UUID.randomUUID();

    mockMvc
        .perform(
            delete("/api/v1/admin/servers/{serverId}", serverId)
                .with(user("operator").roles("STAFF")))
        .andExpect(status().isNoContent());

    verify(adminServerService).delete(serverId, "operator");
  }

  @Test
  void nonStaffCannotDeleteServer() throws Exception {
    mockMvc
        .perform(
            delete("/api/v1/admin/servers/{serverId}", UUID.randomUUID())
                .with(user("member").roles("USER")))
        .andExpect(status().isForbidden());
  }
}
