package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.mapper.AdminUserResponseMapper;
import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.application.service.AdminUserService;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import com.discordia.user.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminUserController.class)
@Import(SecurityConfig.class)
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class AdminUserControllerTest {
  @Autowired private MockMvc mockMvc;

  @MockitoBean private AdminUserService adminUserService;
  @MockitoBean private AdminUserResponseMapper responseMapper;
  @MockitoBean private JwtDecoder jwtDecoder;

  @BeforeEach
  void setUp() {
    useRealMapper();
  }

  @Test
  void staffCanSearchUsers() throws Exception {
    when(adminUserService.search("test", AccountStatus.ACTIVE, 0, 20))
        .thenReturn(new AdminUserPage(List.of(sampleUser(AccountStatus.ACTIVE)), 0, 20, 1, 1));

    mockMvc
        .perform(
            get("/api/v1/admin/users")
                .with(user(OTHER_USER.value()).roles("STAFF"))
                .param("query", "test")
                .param("status", "ACTIVE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].username").value(TEST_USER.value()))
        .andExpect(jsonPath("$.content[0].status").value("ACTIVE"))
        .andExpect(jsonPath("$.totalElements").value(1));
  }

  @Test
  void nonStaffCannotSearchUsers() throws Exception {
    mockMvc
        .perform(get("/api/v1/admin/users").with(user(OTHER_USER.value()).roles("USER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void staffCanOpenUserInvestigation() throws Exception {
    when(adminUserService.find(TEST_USER.value())).thenReturn(sampleUser(AccountStatus.ACTIVE));

    mockMvc
        .perform(
            get("/api/v1/admin/users/{username}", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("STAFF")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value(TEST_USER.value()))
        .andExpect(jsonPath("$.createdAt").value("2026-09-01T12:00:00Z"));
  }

  @Test
  void nonStaffCannotOpenUserInvestigation() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/users/{username}", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("USER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void staffCanSuspendUser() throws Exception {
    when(adminUserService.suspend(TEST_USER.value(), OTHER_USER.value()))
        .thenReturn(sampleUser(AccountStatus.SUSPENDED));

    mockMvc
        .perform(
            post("/api/v1/admin/users/{username}/suspension", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("STAFF")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUSPENDED"));
  }

  @Test
  void staffCanReactivateUser() throws Exception {
    when(adminUserService.reactivate(TEST_USER.value(), OTHER_USER.value()))
        .thenReturn(sampleUser(AccountStatus.ACTIVE));

    mockMvc
        .perform(
            delete("/api/v1/admin/users/{username}/suspension", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("STAFF")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"));
  }

  @Test
  void nonStaffCannotSuspendOrReactivateUser() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/users/{username}/suspension", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("USER")))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            delete("/api/v1/admin/users/{username}/suspension", TEST_USER.value())
                .with(user(OTHER_USER.value()).roles("USER")))
        .andExpect(status().isForbidden());
  }

  private User sampleUser(AccountStatus status) {
    return new User(
        "test@example.com",
        TEST_USER,
        "hash",
        status,
        PlatformRole.USER,
        Instant.parse("2026-09-01T12:00:00Z"),
        null,
        null,
        null,
        null);
  }

  private void useRealMapper() {
    AdminUserResponseMapper mapper = Mappers.getMapper(AdminUserResponseMapper.class);
    when(responseMapper.toResponse(any(User.class)))
        .thenAnswer(invocation -> mapper.toResponse(invocation.getArgument(0)));
    when(responseMapper.toPageResponse(any(AdminUserPage.class)))
        .thenAnswer(invocation -> mapper.toPageResponse(invocation.getArgument(0)));
  }
}
