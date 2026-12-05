package com.discordia.user.adapter.in.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.discordia.user.adapter.in.web.dto.CreateUserRequest;
import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ConcurrentUserRegistrationIntegrationTest {

  private static final int ATTEMPTS = 6;

  @Autowired private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;

  @Autowired private UserProfileRepository userProfileRepository;

  @Autowired private UserIdentityRepository userIdentityRepository;

  @Autowired private UserRepositoryPort userRepositoryPort;

  private final ObjectMapper objectMapper = new ObjectMapper();

  private final ExecutorService executor = Executors.newFixedThreadPool(ATTEMPTS);

  @BeforeEach
  void setUp() {
    userIdentityRepository.deleteAll();
    userProfileRepository.deleteAll();
    userRepository.deleteAll();
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
  }

  @Test
  void shouldReturnConflictForConcurrentDuplicateRegistrations() throws Exception {
    byte[] body =
        objectMapper.writeValueAsBytes(
            new CreateUserRequest("duplicate@example.com", "duplicateuser", "Password123"));

    CountDownLatch start = new CountDownLatch(1);
    List<Future<Integer>> responses = new ArrayList<>();
    for (int i = 0; i < ATTEMPTS; i++) {
      responses.add(
          executor.submit(
              () -> {
                start.await();
                return mockMvc
                    .perform(
                        post("/api/v1/users/")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn()
                    .getResponse()
                    .getStatus();
              }));
    }

    start.countDown();

    List<Integer> statuses = new ArrayList<>();
    for (Future<Integer> response : responses) {
      statuses.add(response.get(30, TimeUnit.SECONDS));
    }

    long created = statuses.stream().filter(status -> status == 201).count();
    long conflicts = statuses.stream().filter(status -> status == 409).count();

    assertEquals(1, created, "exactamente un registro debe crearse: " + statuses);
    assertEquals(ATTEMPTS - 1, conflicts, "el resto debe responder 409: " + statuses);
    assertTrue(
        statuses.stream().noneMatch(status -> status >= 500),
        "ninguna request debe terminar en 5xx: " + statuses);
    assertEquals(1, userRepository.count());
    assertEquals(1, userProfileRepository.count());
  }

  @Test
  void shouldRejectCreationWhenUsernameWasInsertedAfterAvailabilityCheck() {
    User original =
        userRepositoryPort.create(new User("original@example.com", "raceuser", "original-hash"));

    assertThrows(
        DataIntegrityViolationException.class,
        () -> userRepositoryPort.create(new User("other@example.com", "raceuser", "other-hash")));

    User persisted = userRepositoryPort.findByUsername(original.username()).orElseThrow();
    assertEquals(original, persisted);
    assertEquals(1, userRepository.count());
  }

  @Test
  void shouldRejectCreationWhenEmailWasInsertedAfterAvailabilityCheck() {
    User original =
        userRepositoryPort.create(new User("same@example.com", "firstuser", "original-hash"));

    assertThrows(
        DataIntegrityViolationException.class,
        () -> userRepositoryPort.create(new User("same@example.com", "seconduser", "other-hash")));

    assertEquals(original, userRepositoryPort.findByUsername(original.username()).orElseThrow());
    assertEquals(1, userRepository.count());
  }
}
