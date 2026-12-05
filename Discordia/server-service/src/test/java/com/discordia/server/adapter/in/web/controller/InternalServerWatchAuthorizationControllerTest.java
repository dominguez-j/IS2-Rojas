package com.discordia.server.adapter.in.web.controller;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Server;
import com.discordia.server.security.InternalServiceAuthenticationFilter;
import com.discordia.server.security.SecurityConfig;
import java.time.Clock;
import java.util.Optional;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(InternalServerWatchAuthorizationController.class)
@Import({
  SecurityConfig.class,
  InternalServiceAuthenticationFilter.class,
  ServerPermissionVerifier.class
})
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class InternalServerWatchAuthorizationControllerTest {
  private static final UUID SERVER_ID = UUID.randomUUID();
  private static final String PATH = "/internal/servers/{serverId}/watch-authorization";
  private static final String INTERNAL_SECRET = "test-internal-service-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private ServerRepositoryPort servers;
  @MockitoBean private ServerMemberRepositoryPort members;
  @MockitoBean private MemberRoleRepositoryPort memberRoles;
  @MockitoBean private RolePermissionRepositoryPort rolePermissions;
  @MockitoBean private ServerMuteRepositoryPort mutes;
  @MockitoBean private Clock clock;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void authorizesAnExistingMemberWithoutResolvingChannelOrRolePermissions() throws Exception {
    givenServer();
    when(members.existsByServerIdAndUsername(SERVER_ID, "lucia")).thenReturn(true);

    mockMvc.perform(authorizedRequest(SERVER_ID, "  Lucia ")).andExpect(status().isNoContent());
    verify(members).existsByServerIdAndUsername(SERVER_ID, "lucia");
    verifyNoInteractions(memberRoles, rolePermissions, mutes);
  }

  @Test
  void authorizesTheOwner() throws Exception {
    givenServer();

    mockMvc.perform(authorizedRequest(SERVER_ID, "mateo")).andExpect(status().isNoContent());
    verifyNoInteractions(members);
  }

  @Test
  void rejectsAUserWithoutMembership() throws Exception {
    givenServer();

    mockMvc.perform(authorizedRequest(SERVER_ID, "lucia")).andExpect(status().isForbidden());
  }

  @Test
  void returnsNotFoundForAnUnavailableServer() throws Exception {
    mockMvc.perform(authorizedRequest(SERVER_ID, "lucia")).andExpect(status().isNotFound());
    verifyNoInteractions(members);
  }

  @Test
  void rejectsMalformedParameters() throws Exception {
    mockMvc.perform(authorizedRequest(SERVER_ID, "x")).andExpect(status().isUnprocessableEntity());
    mockMvc.perform(authorizedRequest("not-a-uuid", "lucia")).andExpect(status().isBadRequest());
    verifyNoInteractions(servers, members);
  }

  @Test
  void requiresTheInternalCredential() throws Exception {
    mockMvc
        .perform(get(PATH, SERVER_ID).param("username", "lucia"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            get(PATH, SERVER_ID)
                .param("username", "lucia")
                .header("Authorization", "Internal wrong-secret"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(servers, members);
  }

  private void givenServer() {
    Server server = mock(Server.class);
    when(server.serverId()).thenReturn(SERVER_ID);
    when(server.ownerUsername()).thenReturn("mateo");
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server));
  }

  private MockHttpServletRequestBuilder authorizedRequest(Object serverId, String username) {
    return get(PATH, serverId)
        .header("Authorization", "Internal " + INTERNAL_SECRET)
        .param("username", username);
  }
}
