package com.discordia.server.adapter.in.web.controller.icon;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerIconController;
import com.discordia.server.adapter.in.web.mapper.ServerIconResponseMapper;
import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.result.icon.ServerIconUploadTicket;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.application.result.icon.SignedServerIconUpload;
import com.discordia.server.application.service.ServerIconApplicationService;
import com.discordia.server.domain.exception.icon.ServerIconCropInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageFormatInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageTooLargeException;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.exception.icon.ServerIconStorageUnavailableException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ServerIconController.class)
@Import(ServerIconResponseMapper.class)
class ServerIconControllerTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID UPLOAD_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
  private static final IconCrop CROP = new IconCrop(512, 256, 5000, 5000, 8000);
  private static final String CROP_JSON =
      "{\"width\":512,\"height\":256,\"centerX\":5000,\"centerY\":5000,\"radius\":8000}";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerIconApplicationService iconService;

  @Test
  void listsTheIconsOfTheUsersServers() throws Exception {
    when(iconService.listIcons("pedro"))
        .thenReturn(
            List.of(new ServerIconView(SERVER_ID, UPLOAD_ID, null, "https://t", CROP, NOW)));

    mockMvc
        .perform(get("/api/v1/servers/icons").principal(() -> "pedro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.icons[0].serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.icons[0].thumbnailUrl").value("https://t"))
        .andExpect(jsonPath("$.icons[0].crop.radius").value(8000))
        .andExpect(jsonPath("$.icons[0].urlsExpireAt").value(NOW.toString()));
  }

  @Test
  void returnsTheIconOr204() throws Exception {
    when(iconService.getIcon(SERVER_ID, "pedro"))
        .thenReturn(
            Optional.of(new ServerIconView(SERVER_ID, UPLOAD_ID, "https://i", null, CROP, NOW)));
    when(iconService.getIcon(SERVER_ID, "lucia")).thenReturn(Optional.empty());

    mockMvc
        .perform(get("/api/v1/servers/{id}/icon", SERVER_ID).principal(() -> "pedro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uploadId").value(UPLOAD_ID.toString()))
        .andExpect(jsonPath("$.imageUrl").value("https://i"))
        .andExpect(jsonPath("$.crop.width").value(512));
    mockMvc
        .perform(get("/api/v1/servers/{id}/icon", SERVER_ID).principal(() -> "lucia"))
        .andExpect(status().isNoContent());
  }

  @Test
  void returns201WithThePendingUploadAndItsSignedPut() throws Exception {
    when(iconService.requestUpload(
            new RequestServerIconUploadCommand(SERVER_ID, "image/png", 2048L, CROP, "mateo")))
        .thenReturn(
            new ServerIconUploadTicket(
                pending(),
                new SignedServerIconUpload(
                    "https://signed/put", Map.of("Content-Type", "image/png"), NOW)));

    mockMvc
        .perform(upload("image/png"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.uploadId").value(UPLOAD_ID.toString()))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.upload.method").value("PUT"))
        .andExpect(jsonPath("$.upload.headers.Content-Type").value("image/png"))
        .andExpect(jsonPath("$.upload.expiresAt").value(NOW.toString()));
  }

  @Test
  void describesEachRejection() throws Exception {
    when(iconService.requestUpload(any()))
        .thenAnswer(
            invocation -> {
              RequestServerIconUploadCommand command = invocation.getArgument(0);
              throw switch (command.contentType()) {
                case "image/gif" -> new ServerIconImageFormatInvalidException("format");
                case "image/big" -> new ServerIconImageTooLargeException("big");
                case "image/crop" -> new ServerIconCropInvalidException("crop");
                case "image/denied" -> new ServerAccessDeniedException("denied");
                default -> new ServerIconStorageUnavailableException("down", null);
              };
            });

    mockMvc
        .perform(upload("image/gif"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.type").value(ServerIconImageFormatInvalidException.PROBLEM_TYPE));
    mockMvc
        .perform(upload("image/big"))
        .andExpect(status().is(413))
        .andExpect(jsonPath("$.type").value(ServerIconImageTooLargeException.PROBLEM_TYPE));
    mockMvc
        .perform(upload("image/crop"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.type").value(ServerIconCropInvalidException.PROBLEM_TYPE));
    mockMvc.perform(upload("image/denied")).andExpect(status().isForbidden());
    mockMvc.perform(upload("image/down")).andExpect(status().isServiceUnavailable());
  }

  @Test
  void rejectsABodyWithoutCrop() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/servers/{id}/icon/uploads", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\",\"sizeBytes\":10}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void reportsTheStatusOfAnUpload() throws Exception {
    when(iconService.getUpload(SERVER_ID, UPLOAD_ID, "mateo"))
        .thenReturn(pending().reject("INVALID_IMAGE"));

    mockMvc
        .perform(
            get("/api/v1/servers/{id}/icon/uploads/{uploadId}", SERVER_ID, UPLOAD_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"))
        .andExpect(jsonPath("$.current").value(false))
        .andExpect(jsonPath("$.thumbnailState").value("PENDING"))
        .andExpect(jsonPath("$.rejectionReason").value("INVALID_IMAGE"));
  }

  @Test
  void updatesTheCropOrAnswers404WhenTheIconChanged() throws Exception {
    when(iconService.updateCrop(
            new UpdateServerIconCropCommand(SERVER_ID, UPLOAD_ID, CROP, "mateo")))
        .thenReturn(new ServerIconView(SERVER_ID, UPLOAD_ID, "https://i", null, CROP, NOW));

    mockMvc
        .perform(crop("mateo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.crop.centerX").value(5000));

    when(iconService.updateCrop(
            new UpdateServerIconCropCommand(SERVER_ID, UPLOAD_ID, CROP, "lucia")))
        .thenThrow(new ServerIconNotFoundException("gone"));
    mockMvc.perform(crop("lucia")).andExpect(status().isNotFound());
  }

  @Test
  void removesTheIcon() throws Exception {
    mockMvc
        .perform(delete("/api/v1/servers/{id}/icon", SERVER_ID).principal(() -> "mateo"))
        .andExpect(status().isNoContent());
    verify(iconService).removeIcon(SERVER_ID, "mateo");

    doThrow(new ServerAccessDeniedException("denied"))
        .when(iconService)
        .removeIcon(SERVER_ID, "pedro");
    mockMvc
        .perform(delete("/api/v1/servers/{id}/icon", SERVER_ID).principal(() -> "pedro"))
        .andExpect(status().isForbidden());
  }

  private static MockHttpServletRequestBuilder upload(String contentType) {
    return post("/api/v1/servers/{id}/icon/uploads", SERVER_ID)
        .principal(() -> "mateo")
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            "{\"contentType\":\""
                + contentType
                + "\",\"sizeBytes\":2048,\"crop\":"
                + CROP_JSON
                + "}");
  }

  private static MockHttpServletRequestBuilder crop(String user) {
    return patch("/api/v1/servers/{id}/icon", SERVER_ID)
        .principal(() -> user)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"uploadId\":\"" + UPLOAD_ID + "\",\"crop\":" + CROP_JSON + "}");
  }

  private static ServerIconUpload pending() {
    return ServerIconUpload.pending(
        UPLOAD_ID,
        SERVER_ID,
        new ServerIconUploadRequest("image/png", 2048),
        CROP,
        "mateo",
        NOW,
        NOW.plusSeconds(600));
  }
}
