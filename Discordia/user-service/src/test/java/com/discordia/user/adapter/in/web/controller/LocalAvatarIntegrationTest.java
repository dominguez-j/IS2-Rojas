package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "avatar-local.enabled=true",
      "avatar-local.public-base-url=http://localhost:8082",
      "avatar-local.max-bytes=5000000",
      "outbox.poll-interval-ms=3600000"
    })
@AutoConfigureMockMvc
class LocalAvatarIntegrationTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Path STORAGE = createStorage();

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry registry) {
    registry.add("avatar-local.storage-dir", STORAGE::toString);
  }

  @Autowired private MockMvc mvc;
  @Autowired private UserApplicationService users;
  @Autowired private AvatarThumbnailRepositoryPort thumbnails;

  @BeforeEach
  void createUsers() {
    users.createUser("avatar@example.com", "testuser", "Password123");
    users.createUser("other@example.com", "otheruser", "Password123");
  }

  @AfterAll
  static void cleanStorage() throws Exception {
    try (var files = Files.walk(STORAGE)) {
      files
          .sorted((left, right) -> right.compareTo(left))
          .forEach(
              path -> {
                try {
                  Files.deleteIfExists(path);
                } catch (Exception ignored) {
                  // La limpieza del directorio temporal no forma parte del contrato del test.
                }
              });
    }
  }

  @Test
  void uploadsValidatesAndServesTheAvatarAndThumbnail() throws Exception {
    var upload =
        JSON.readTree(
            mvc.perform(
                    post("/api/v1/users/profiles/testuser/avatar")
                        .with(jwt().jwt(jwt -> jwt.subject("testuser")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/png\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    var uploadId = upload.path("uploadId").asString();
    var uploadPath = URI.create(upload.path("url").asString()).getPath();
    var image = png();

    mvc.perform(put(uploadPath).contentType(MediaType.IMAGE_PNG).content(image))
        .andExpect(status().isOk());

    var avatar =
        JSON.readTree(
            mvc.perform(
                    get("/api/v1/users/profiles/testuser/avatar")
                        .with(jwt().jwt(jwt -> jwt.subject("testuser"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadId").value(uploadId))
                .andReturn()
                .getResponse()
                .getContentAsString());
    var avatarBytes =
        mvc.perform(get(URI.create(avatar.path("url").asString()).getPath()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(avatarBytes).isEqualTo(image);

    var thumbnail =
        JSON.readTree(
            mvc.perform(
                    get("/api/v1/users/profiles/testuser/avatar/thumbnail")
                        .with(jwt().jwt(jwt -> jwt.subject("testuser"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadId").value(uploadId))
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(thumbnail.path("url").asString()).contains("/thumbnails/" + uploadId);
    assertThat(
            thumbnails
                .findById(java.util.UUID.fromString(uploadId))
                .orElseThrow()
                .contentType()
                .value())
        .isEqualTo("image/webp");
    assertThat(
            mvc.perform(get(URI.create(thumbnail.path("url").asString()).getPath()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray())
        .isNotEmpty();

    mvc.perform(
            get("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(jwt -> jwt.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value(avatar.path("url").asString()));
  }

  private static byte[] png() throws Exception {
    var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
    var graphics = image.createGraphics();
    graphics.setColor(java.awt.Color.BLUE);
    graphics.fillRect(0, 0, 64, 64);
    graphics.dispose();
    try (var output = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", output);
      return output.toByteArray();
    }
  }

  private static Path createStorage() {
    try {
      return Files.createTempDirectory("discordia-local-avatar-");
    } catch (Exception failure) {
      throw new IllegalStateException("Could not create local avatar test directory", failure);
    }
  }
}
