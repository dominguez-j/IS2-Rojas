package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.valueObject.Email;
import com.discordia.user.domain.model.valueObject.Username;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class UserFieldLimitsIntegrationTest {
  private static final String USERS_URL = "/api/v1/users/";
  private static final String DOMAIN = "@example.com";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository profileRepository;
  @Autowired private UserApplicationService userApplicationService;
  @Autowired private UserIdentityRepository identityRepository;

  @BeforeEach
  void setUp() {
    identityRepository.deleteAll();
    profileRepository.deleteAll();
    userRepository.deleteAll();
  }

  @Test
  void shouldCreateAndPersistUserWithMaxLengthUsernameAndEmail() throws Exception {
    String username = "a".repeat(Username.MAX_LENGTH);
    String email = emailWithLength(Email.MAX_LENGTH);

    mockMvc
        .perform(createRequest(email, username))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.username").value(username))
        .andExpect(jsonPath("$.email").value(email));
    assertThat(userRepository.findById(username)).isPresent();
  }

  @Test
  void shouldCreateUserWithMinLengthUsername() throws Exception {
    mockMvc
        .perform(createRequest("min@example.com", "a".repeat(Username.MIN_LENGTH)))
        .andExpect(status().isCreated());
  }

  @ParameterizedTest
  @ValueSource(ints = {Username.MIN_LENGTH - 1, Username.MAX_LENGTH + 1})
  void shouldRejectCreationWithUsernameOutsideLimits(int length) throws Exception {
    mockMvc
        .perform(createRequest("owner@example.com", "a".repeat(length)))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldRejectCreationWithEmailLongerThanMaxLength() throws Exception {
    mockMvc
        .perform(createRequest(emailWithLength(Email.MAX_LENGTH + 1), "testuser"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldUpdateEmailAtMaxLengthAndPreserveUsername() throws Exception {
    String ownerUsername = createOwner();
    String email = emailWithLength(Email.MAX_LENGTH);

    mockMvc
        .perform(updateRequest(ownerUsername, email))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value(ownerUsername))
        .andExpect(jsonPath("$.email").value(email));
  }

  @ParameterizedTest
  @ValueSource(ints = {Username.MIN_LENGTH - 1, Username.MAX_LENGTH + 1})
  void shouldRejectUpdateWithUsernamePathOutsideLimits(int length) throws Exception {
    String ownerUsername = createOwner();

    mockMvc
        .perform(
            patch(USERS_URL + "{username}", "b".repeat(length))
                .with(jwt().jwt(j -> j.subject(ownerUsername)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"owner@example.com\"}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldRejectUpdateWithEmailLongerThanMaxLength() throws Exception {
    String ownerUsername = createOwner();

    mockMvc
        .perform(updateRequest(ownerUsername, emailWithLength(Email.MAX_LENGTH + 1)))
        .andExpect(status().isUnprocessableContent());
  }

  private String createOwner() {
    return userApplicationService
        .createUser("owner@example.com", "testuser", "Password123")
        .username()
        .value();
  }

  private static RequestBuilder createRequest(String email, String username) {
    return post(USERS_URL)
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            """
            {"email":"%s","username":"%s","password":"Password123"}"""
                .formatted(email, username));
  }

  private static RequestBuilder updateRequest(String ownerUsername, String email) {
    return patch(USERS_URL + "{username}", ownerUsername)
        .with(jwt().jwt(j -> j.subject(ownerUsername)))
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            """
            {"email":"%s"}"""
                .formatted(email));
  }

  private static String emailWithLength(int length) {
    return "a".repeat(length - DOMAIN.length()) + DOMAIN;
  }
}
