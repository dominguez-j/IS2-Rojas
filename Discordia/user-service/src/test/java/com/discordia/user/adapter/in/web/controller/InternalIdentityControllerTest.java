package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.IdentityVerificationRequest;
import com.discordia.user.application.port.in.FederatedLoginUseCase;
import com.discordia.user.application.port.in.VerifyDevicePinUseCase;
import com.discordia.user.application.port.in.VerifyIdentityUseCase;
import com.discordia.user.application.port.in.VerifyTwoFactorUseCase;
import com.discordia.user.application.result.TwoFactorVerification;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.DevicePinLockedException;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.model.PlatformRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

@WebMvcTest(InternalIdentityController.class)
class InternalIdentityControllerTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-identity-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private VerifyIdentityUseCase verifyIdentityUseCase;

  @MockitoBean private FederatedLoginUseCase federatedLoginUseCase;

  @MockitoBean private VerifyDevicePinUseCase verifyDevicePinUseCase;

  @MockitoBean private VerifyTwoFactorUseCase verifyTwoFactorUseCase;

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    IdentityVerificationRequest request = new IdentityVerificationRequest("", "");

    mockMvc
        .perform(
            post("/internal/identity/verify")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn200WhenFederatedIdentityIsValid() throws Exception {
    var request =
        new com.discordia.user.adapter.in.web.dto.FederatedIdentityVerificationRequest(
            "google", "id-token");

    when(federatedLoginUseCase.execute(any())).thenReturn(new VerifiedIdentity(TEST_USER));

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").doesNotExist())
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldReturn401WhenFederatedIdentityIsInvalid() throws Exception {
    var request =
        new com.discordia.user.adapter.in.web.dto.FederatedIdentityVerificationRequest(
            "google", "id-token");

    when(federatedLoginUseCase.execute(any()))
        .thenThrow(new InvalidFederatedIdentityException("invalid"));

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.detail").value("invalid_federated_identity"));
  }

  @Test
  void shouldReturn502WhenFederatedProviderIsUnavailable() throws Exception {
    var request =
        new com.discordia.user.adapter.in.web.dto.FederatedIdentityVerificationRequest(
            "google", "id-token");

    when(federatedLoginUseCase.execute(any()))
        .thenThrow(new FederatedProviderUnavailableException("down", null));

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.detail").value("federated_provider_unavailable"));
  }

  @Test
  void shouldReturn200WhenPinIsValid() throws Exception {
    when(verifyDevicePinUseCase.execute(any())).thenReturn(new VerifiedIdentity(TEST_USER));

    mockMvc
        .perform(pinRequest("482915"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldReturn401WithGenericErrorWhenPinIsInvalid() throws Exception {
    when(verifyDevicePinUseCase.execute(any()))
        .thenThrow(new InvalidCredentialsException("Invalid PIN"));

    mockMvc
        .perform(pinRequest("000000"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.detail").value("invalid_credentials"));
  }

  @Test
  void shouldReturn423WithRetryAfterWhenPinIsLocked() throws Exception {
    when(verifyDevicePinUseCase.execute(any()))
        .thenThrow(new DevicePinLockedException(Instant.now().plusSeconds(300)));

    mockMvc
        .perform(pinRequest("000000"))
        .andExpect(status().isLocked())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.detail").value("pin_locked"));
  }

  @Test
  void shouldReturn422WhenPinIsNotNumeric() throws Exception {
    mockMvc.perform(pinRequest("abc123")).andExpect(status().isUnprocessableContent());
  }

  private RequestBuilder pinRequest(String pin) throws Exception {
    return post("/internal/identity/pin")
        .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            objectMapper.writeValueAsString(
                Map.of("deviceId", "device-1234", "deviceSecret", "raw-secret", "pin", pin)));
  }

  @Test
  void shouldTellTheGatewayWhenTheSecondFactorIsRequired() throws Exception {
    when(verifyIdentityUseCase.execute(any()))
        .thenReturn(new VerifiedIdentity(TEST_USER, PlatformRole.USER, true));

    mockMvc
        .perform(
            post("/internal/identity/verify")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new IdentityVerificationRequest("testuser", "Password123"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.twoFactorRequired").value(true));
  }

  @Test
  void shouldReportRecoveryCodeUsageWhenTheSecondFactorIsValid() throws Exception {
    when(verifyTwoFactorUseCase.execute(any()))
        .thenReturn(new TwoFactorVerification(new VerifiedIdentity(TEST_USER), true, 9));

    mockMvc
        .perform(twoFactorRequest("k7mq-2xpd"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.recoveryCodeUsed").value(true))
        .andExpect(jsonPath("$.remainingRecoveryCodes").value(9));
  }

  @Test
  void shouldReturn400WhenTheSecondFactorIsInvalid() throws Exception {
    when(verifyTwoFactorUseCase.execute(any())).thenThrow(new InvalidTwoFactorCodeException());

    mockMvc
        .perform(twoFactorRequest("000000"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_two_factor_code"));
  }

  private RequestBuilder twoFactorRequest(String code) throws Exception {
    return post("/internal/identity/two-factor")
        .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
        .contentType(MediaType.APPLICATION_JSON)
        .content(objectMapper.writeValueAsString(Map.of("username", "testuser", "code", code)));
  }
}
