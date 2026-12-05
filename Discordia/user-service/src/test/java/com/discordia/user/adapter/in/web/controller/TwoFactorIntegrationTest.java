package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserEntity;
import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.adapter.out.persistence.repository.twofactor.RecoveryCodeRepository;
import com.discordia.user.adapter.out.persistence.repository.twofactor.TwoFactorRepository;
import com.discordia.user.adapter.out.security.BCryptPasswordHasher;
import com.discordia.user.adapter.out.security.TotpTestCodes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class TwoFactorIntegrationTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-identity-secret-change-me-32bytes";
  private static final String BASE = "/api/v1/users/me/two-factor";
  private static final String PASSWORD = "Password123";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository userProfileRepository;
  @Autowired private UserIdentityRepository userIdentityRepository;
  @Autowired private TwoFactorRepository twoFactorRepository;
  @Autowired private RecoveryCodeRepository recoveryCodeRepository;
  @Autowired private BCryptPasswordHasher passwordHasher;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    cleanUp();
    UserEntity user = new UserEntity();
    user.setEmail("test@example.com");
    user.setUsername("testuser");
    user.setPassword(passwordHasher.hash(PASSWORD));
    user.setCreatedAt(Instant.now());
    userRepository.save(user);
  }

  @AfterEach
  void cleanUp() {
    recoveryCodeRepository.deleteAll();
    twoFactorRepository.deleteAll();
    userIdentityRepository.deleteAll();
    userProfileRepository.deleteAll();
    userRepository.deleteAll();
  }

  @Test
  void shouldNotAskForTheSecondFactorUntilItIsConfirmed() throws Exception {
    String secret = startSetup();

    verifyPassword().andExpect(jsonPath("$.twoFactorRequired").value(false));
    assertThat(twoFactorRepository.findAll())
        .singleElement()
        .satisfies(row -> assertThat(row.getSecretCiphertext()).doesNotContain(secret));
  }

  @Test
  void shouldActivateWithAValidCodeAndReturnTenRecoveryCodes() throws Exception {
    String secret = startSetup();

    JsonNode codes = confirm(TotpTestCodes.codeAt(secret, Instant.now()));

    assertThat(codes).hasSize(10);
    assertThat(codes.get(0).asText()).matches("^[a-z2-9]{4}-[a-z2-9]{4}$");
    assertThat(recoveryCodeRepository.findAll())
        .allSatisfy(row -> assertThat(row.getCodeHash()).doesNotContain(codes.get(0).asText()));
    verifyPassword().andExpect(jsonPath("$.twoFactorRequired").value(true));
    authenticated(get(BASE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.remainingRecoveryCodes").value(10));
  }

  @Test
  void shouldRejectAWrongConfirmationCode() throws Exception {
    String secret = startSetup();
    String wrong = TotpTestCodes.codeAt(secret, Instant.now().minusSeconds(300));

    authenticated(post(BASE + "/confirmation"), Map.of("code", wrong))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_two_factor_code"));
    verifyPassword().andExpect(jsonPath("$.twoFactorRequired").value(false));
  }

  @Test
  void shouldVerifyTheLoginCodeOnlyOnce() throws Exception {
    String secret = startSetup();
    confirm(TotpTestCodes.codeAt(secret, Instant.now()));
    String next = TotpTestCodes.codeAt(secret, Instant.now().plusSeconds(30));

    verifySecondFactor(next)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.recoveryCodeUsed").value(false));
    verifySecondFactor(next)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_two_factor_code"));
  }

  @Test
  void shouldAcceptEachRecoveryCodeOnlyOnce() throws Exception {
    String secret = startSetup();
    String recoveryCode = confirm(TotpTestCodes.codeAt(secret, Instant.now())).get(3).asText();

    verifySecondFactor(recoveryCode.toUpperCase())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.recoveryCodeUsed").value(true))
        .andExpect(jsonPath("$.remainingRecoveryCodes").value(9));
    verifySecondFactor(recoveryCode).andExpect(status().isBadRequest());
  }

  @Test
  void shouldRegenerateRecoveryCodesInvalidatingThePreviousOnes() throws Exception {
    String secret = startSetup();
    String oldCode = confirm(TotpTestCodes.codeAt(secret, Instant.now())).get(0).asText();

    authenticated(post(BASE + "/recovery-codes"), Map.of("password", PASSWORD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.recoveryCodes.length()").value(10));
    verifySecondFactor(oldCode).andExpect(status().isBadRequest());
  }

  @Test
  void shouldDisableOnlyWithTheRightPassword() throws Exception {
    String secret = startSetup();
    confirm(TotpTestCodes.codeAt(secret, Instant.now()));

    authenticated(delete(BASE), Map.of("password", "WrongPassword1"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_password"));
    authenticated(delete(BASE), Map.of("password", PASSWORD)).andExpect(status().isNoContent());

    verifyPassword().andExpect(jsonPath("$.twoFactorRequired").value(false));
    assertThat(recoveryCodeRepository.findAll()).isEmpty();
    authenticated(delete(BASE), Map.of("password", PASSWORD)).andExpect(status().isConflict());
  }

  @Test
  void shouldNotStartASecondSetupWhileEnabled() throws Exception {
    String secret = startSetup();
    confirm(TotpTestCodes.codeAt(secret, Instant.now()));

    authenticated(post(BASE + "/setup"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("two_factor_already_enabled"));
  }

  @Test
  void shouldRejectSecondFactorVerificationWithoutGatewayCredential() throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/two-factor")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("username", "testuser", "code", "123456"))))
        .andExpect(status().isUnauthorized());
  }

  private String startSetup() throws Exception {
    String body =
        authenticated(post(BASE + "/setup"))
            .andExpect(status().isCreated())
            .andExpect(
                jsonPath("$.otpauthUri")
                    .value(
                        org.hamcrest.Matchers.startsWith(
                            "otpauth://totp/Discordia:testuser?secret=")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("secret").asText();
  }

  private JsonNode confirm(String code) throws Exception {
    String body =
        authenticated(post(BASE + "/confirmation"), Map.of("code", code))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("recoveryCodes");
  }

  private ResultActions verifyPassword() throws Exception {
    return internal(
            "/internal/identity/verify", Map.of("identifier", "testuser", "password", PASSWORD))
        .andExpect(status().isOk());
  }

  private ResultActions verifySecondFactor(String code) throws Exception {
    return internal("/internal/identity/two-factor", Map.of("username", "testuser", "code", code));
  }

  private ResultActions internal(String path, Map<String, String> body) throws Exception {
    return mockMvc.perform(
        post(path)
            .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private ResultActions authenticated(MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc.perform(request.with(jwt().jwt(token -> token.subject("testuser"))));
  }

  private ResultActions authenticated(
      MockHttpServletRequestBuilder request, Map<String, String> body) throws Exception {
    return authenticated(
        request
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }
}
