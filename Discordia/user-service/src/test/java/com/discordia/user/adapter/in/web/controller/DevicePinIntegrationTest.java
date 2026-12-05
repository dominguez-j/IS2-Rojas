package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserEntity;
import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.devicepin.DevicePinRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.adapter.out.persistence.repository.twofactor.RecoveryCodeRepository;
import com.discordia.user.adapter.out.persistence.repository.twofactor.TwoFactorRepository;
import com.discordia.user.adapter.out.security.BCryptPasswordHasher;
import com.discordia.user.adapter.out.security.TotpTestCodes;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class DevicePinIntegrationTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-identity-secret-change-me-32bytes";
  private static final String DEVICE_ID = "3f2b8c1e-4d5a-4b6c-9e8f-0a1b2c3d4e5f";
  private static final String PIN = "482915";
  private static final String PASSWORD = "Password123";
  private static final String TWO_FACTOR = "/api/v1/users/me/two-factor";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository userProfileRepository;
  @Autowired private UserIdentityRepository userIdentityRepository;
  @Autowired private DevicePinRepository devicePinRepository;
  @Autowired private TwoFactorRepository twoFactorRepository;
  @Autowired private RecoveryCodeRepository recoveryCodeRepository;
  @Autowired private BCryptPasswordHasher passwordHasher;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    devicePinRepository.deleteAll();
    recoveryCodeRepository.deleteAll();
    twoFactorRepository.deleteAll();
    userIdentityRepository.deleteAll();
    userProfileRepository.deleteAll();
    userRepository.deleteAll();
    UserEntity user = new UserEntity();
    user.setEmail("test@example.com");
    user.setUsername("testuser");
    user.setPassword(passwordHasher.hash(PASSWORD));
    user.setCreatedAt(Instant.now());
    userRepository.save(user);
  }

  @Test
  void shouldAuthenticateWithPinOnTheDeviceThatConfiguredIt() throws Exception {
    String secret = configurePin(PIN);

    verifyPin(DEVICE_ID, secret, PIN)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldNotStoreThePinInPlainText() throws Exception {
    configurePin(PIN);

    assertThat(devicePinRepository.findAll())
        .singleElement()
        .satisfies(pin -> assertThat(pin.getPinHash()).isNotEqualTo(PIN));
  }

  @Test
  void shouldRejectPinFromAnotherDevice() throws Exception {
    String secret = configurePin(PIN);

    verifyPin("another-device-0001", secret, PIN).andExpect(status().isUnauthorized());
    verifyPin(DEVICE_ID, "secret-of-another-device", PIN).andExpect(status().isUnauthorized());
  }

  @Test
  void shouldLockPinAfterFiveFailedAttempts() throws Exception {
    String secret = configurePin(PIN);

    for (int attempt = 1; attempt < 5; attempt++) {
      verifyPin(DEVICE_ID, secret, "000000").andExpect(status().isUnauthorized());
    }
    verifyPin(DEVICE_ID, secret, "000000")
        .andExpect(status().isLocked())
        .andExpect(jsonPath("$.detail").value("pin_locked"));
    verifyPin(DEVICE_ID, secret, PIN).andExpect(status().isLocked());
  }

  @Test
  void shouldInvalidatePreviousSecretAndLockWhenPinIsReconfigured() throws Exception {
    String oldSecret = configurePin(PIN);
    for (int attempt = 0; attempt < 5; attempt++) {
      verifyPin(DEVICE_ID, oldSecret, "000000");
    }

    String newSecret = configurePin("135790");

    verifyPin(DEVICE_ID, oldSecret, "135790").andExpect(status().isUnauthorized());
    verifyPin(DEVICE_ID, newSecret, "135790").andExpect(status().isOk());
  }

  @Test
  void shouldRequireAuthenticationToConfigurePin() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/users/me/device-pins")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(PIN, PASSWORD, null)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void shouldRejectPinsShorterThanSixDigits() throws Exception {
    configure(body("12345", PASSWORD, null)).andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldNotConfigurePinWithTheAccessTokenAlone() throws Exception {
    configure(body(PIN, null, null)).andExpect(status().isUnprocessableContent());
    configure(body(PIN, "WrongPassword1", null))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_password"));

    assertThat(devicePinRepository.findAll()).isEmpty();
  }

  @Test
  void shouldAskForTheSecondFactorWhenTheAccountHasIt() throws Exception {
    String totpSecret = enableTwoFactor();

    configure(body(PIN, PASSWORD, null))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("two_factor_code_required"));
    configure(body(PIN, PASSWORD, "000000"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("invalid_two_factor_code"));
    assertThat(devicePinRepository.findAll()).isEmpty();

    String code = TotpTestCodes.codeAt(totpSecret, Instant.now().plusSeconds(30));
    configure(body(PIN, PASSWORD, code)).andExpect(status().isCreated());
  }

  @Test
  void shouldNotConfigurePinForAccountsWithoutPassword() throws Exception {
    UserEntity user = userRepository.findAll().getFirst();
    user.setPassword(null);
    userRepository.save(user);

    configure(body(PIN, PASSWORD, null))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("pin_requires_password"));
  }

  @Test
  void shouldRevokePinsWhenTheSecondFactorIsEnabled() throws Exception {
    String secret = configurePin(PIN);

    enableTwoFactor();

    verifyPin(DEVICE_ID, secret, PIN).andExpect(status().isUnauthorized());
    assertThat(devicePinRepository.findAll()).isEmpty();
  }

  @Test
  void shouldRevokePinsWhenTheSecondFactorIsDisabled() throws Exception {
    String totpSecret = enableTwoFactor();
    String code = TotpTestCodes.codeAt(totpSecret, Instant.now().plusSeconds(30));
    String response =
        configure(body(PIN, PASSWORD, code))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String secret = objectMapper.readTree(response).get("deviceSecret").asText();

    mockMvc
        .perform(
            delete(TWO_FACTOR)
                .with(jwt().jwt(token -> token.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
        .andExpect(status().isNoContent());

    verifyPin(DEVICE_ID, secret, PIN).andExpect(status().isUnauthorized());
  }

  @Test
  void shouldRejectPinVerificationWithoutGatewayCredential() throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/pin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("deviceId", DEVICE_ID, "deviceSecret", "secret", "pin", PIN))))
        .andExpect(status().isUnauthorized());
  }

  private String configurePin(String pin) throws Exception {
    String response =
        configure(body(pin, PASSWORD, null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.deviceId").value(DEVICE_ID))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(response).get("deviceSecret").asText();
  }

  private ResultActions verifyPin(String deviceId, String secret, String pin) throws Exception {
    return mockMvc.perform(
        post("/internal/identity/pin")
            .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                objectMapper.writeValueAsString(
                    Map.of("deviceId", deviceId, "deviceSecret", secret, "pin", pin))));
  }

  private ResultActions configure(String body) throws Exception {
    return mockMvc.perform(
        post("/api/v1/users/me/device-pins")
            .with(jwt().jwt(token -> token.subject("testuser")))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private String body(String pin, String password, String twoFactorCode) throws Exception {
    Map<String, String> body = new HashMap<>();
    body.put("deviceId", DEVICE_ID);
    body.put("pin", pin);
    body.put("password", password);
    body.put("twoFactorCode", twoFactorCode);
    return objectMapper.writeValueAsString(body);
  }

  /** Activa el 2FA de la cuenta y devuelve el secreto TOTP para generar códigos. */
  private String enableTwoFactor() throws Exception {
    String setup =
        mockMvc
            .perform(
                post(TWO_FACTOR + "/setup").with(jwt().jwt(token -> token.subject("testuser"))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String secret = objectMapper.readTree(setup).get("secret").asText();
    mockMvc
        .perform(
            post(TWO_FACTOR + "/confirmation")
                .with(jwt().jwt(token -> token.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("code", TotpTestCodes.codeAt(secret, Instant.now())))))
        .andExpect(status().isOk());
    return secret;
  }
}
