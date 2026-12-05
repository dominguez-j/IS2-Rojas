package com.discordia.server.adapter.in.web.controller.emoji;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerEmojiController;
import com.discordia.server.adapter.in.web.mapper.ServerEmojiResponseMapper;
import com.discordia.server.application.result.emoji.EmojiUploadTicket;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;
import com.discordia.server.application.result.emoji.ServerEmojiView;
import com.discordia.server.application.result.emoji.SignedEmojiUpload;
import com.discordia.server.application.service.ServerEmojiApplicationService;
import com.discordia.server.domain.exception.emoji.EmojiCapacityExceededException;
import com.discordia.server.domain.exception.emoji.EmojiImageFormatInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiImageTooLargeException;
import com.discordia.server.domain.exception.emoji.EmojiNameAlreadyExistsException;
import com.discordia.server.domain.exception.emoji.EmojiNotFoundException;
import com.discordia.server.domain.exception.emoji.EmojiStorageUnavailableException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ServerEmojiController.class)
@Import(ServerEmojiResponseMapper.class)
class ServerEmojiControllerTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID EMOJI_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final Instant NOW = Instant.parse("2026-11-03T12:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerEmojiApplicationService emojiService;

  @Test
  void listsTheEmojisWithTheirStatusSignedImageAndCapacity() throws Exception {
    ServerEmoji available = pending().approve("emojis/" + EMOJI_ID, "image/png", 10);
    ServerEmoji deleted = available.delete("mateo", NOW);
    when(emojiService.getEmojis(SERVER_ID, "pedro"))
        .thenReturn(
            new ServerEmojiCatalog(
                List.of(
                    new ServerEmojiView(available, "https://signed/a"),
                    new ServerEmojiView(deleted, "https://signed/b")),
                1,
                50,
                false));

    mockMvc
        .perform(get("/api/v1/servers/{id}/emojis", SERVER_ID).principal(() -> "pedro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.used").value(1))
        .andExpect(jsonPath("$.capacity").value(50))
        .andExpect(jsonPath("$.canManage").value(false))
        .andExpect(jsonPath("$.emojis[0].emojiId").value(EMOJI_ID.toString()))
        .andExpect(jsonPath("$.emojis[0].status").value("AVAILABLE"))
        .andExpect(jsonPath("$.emojis[0].imageUrl").value("https://signed/a"))
        .andExpect(jsonPath("$.emojis[0].available").value(true))
        .andExpect(jsonPath("$.emojis[1].available").value(false));
  }

  @Test
  void returns201WithThePendingEmojiAndItsSignedUpload() throws Exception {
    when(emojiService.requestUpload(SERVER_ID, "party", "image/gif", 2048L, "mateo"))
        .thenReturn(
            new EmojiUploadTicket(
                pending(),
                new SignedEmojiUpload(
                    "https://signed/put", Map.of("Content-Type", "image/gif"), NOW)));

    mockMvc
        .perform(request("party"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.emoji.emojiId").value(EMOJI_ID.toString()))
        .andExpect(jsonPath("$.emoji.status").value("PENDING"))
        .andExpect(jsonPath("$.emoji.imageUrl").doesNotExist())
        .andExpect(jsonPath("$.upload.url").value("https://signed/put"))
        .andExpect(jsonPath("$.upload.method").value("PUT"))
        .andExpect(jsonPath("$.upload.headers.Content-Type").value("image/gif"))
        .andExpect(jsonPath("$.upload.expiresAt").value(NOW.toString()));
  }

  @Test
  void separatesTheConflictsByType() throws Exception {
    when(emojiService.requestUpload(any(), eq("taken"), anyString(), anyLong(), anyString()))
        .thenThrow(new EmojiNameAlreadyExistsException("taken"));
    when(emojiService.requestUpload(any(), eq("full"), anyString(), anyLong(), anyString()))
        .thenThrow(new EmojiCapacityExceededException("full"));

    mockMvc
        .perform(request("taken"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value(EmojiNameAlreadyExistsException.PROBLEM_TYPE));
    mockMvc
        .perform(request("full"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value(EmojiCapacityExceededException.PROBLEM_TYPE));
  }

  @Test
  void describesTheInvalidFiles() throws Exception {
    when(emojiService.requestUpload(any(), eq("format"), anyString(), anyLong(), anyString()))
        .thenThrow(new EmojiImageFormatInvalidException("format"));
    when(emojiService.requestUpload(any(), eq("big"), anyString(), anyLong(), anyString()))
        .thenThrow(new EmojiImageTooLargeException("big"));

    mockMvc
        .perform(request("format"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.type").value(EmojiImageFormatInvalidException.PROBLEM_TYPE));
    mockMvc
        .perform(request("big"))
        .andExpect(status().is(413))
        .andExpect(jsonPath("$.type").value(EmojiImageTooLargeException.PROBLEM_TYPE));
  }

  @Test
  void returns403WithoutPermissionAnd503WithoutStorage() throws Exception {
    when(emojiService.requestUpload(any(), eq("denied"), anyString(), anyLong(), anyString()))
        .thenThrow(new ServerAccessDeniedException("denied"));
    when(emojiService.requestUpload(any(), eq("down"), anyString(), anyLong(), anyString()))
        .thenThrow(new EmojiStorageUnavailableException("down"));

    mockMvc.perform(request("denied")).andExpect(status().isForbidden());
    mockMvc.perform(request("down")).andExpect(status().isServiceUnavailable());
  }

  @Test
  void returns422WhenTheBodyIsIncomplete() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/servers/{id}/emojis", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"party\"}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void returns204WhenDeletedAnd404WhenMissing() throws Exception {
    mockMvc
        .perform(
            delete("/api/v1/servers/{id}/emojis/{emojiId}", SERVER_ID, EMOJI_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNoContent());
    verify(emojiService).deleteEmoji(SERVER_ID, EMOJI_ID, "mateo");

    doThrow(new EmojiNotFoundException("missing"))
        .when(emojiService)
        .deleteEmoji(SERVER_ID, EMOJI_ID, "lucia");
    mockMvc
        .perform(
            delete("/api/v1/servers/{id}/emojis/{emojiId}", SERVER_ID, EMOJI_ID)
                .principal(() -> "lucia"))
        .andExpect(status().isNotFound());
  }

  private static MockHttpServletRequestBuilder request(String name) {
    return post("/api/v1/servers/{id}/emojis", SERVER_ID)
        .principal(() -> "mateo")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"name\":\"" + name + "\",\"contentType\":\"image/gif\",\"sizeBytes\":2048}");
  }

  private static ServerEmoji pending() {
    return ServerEmoji.pending(
        EMOJI_ID,
        SERVER_ID,
        "party",
        new EmojiUpload("image/gif", 2048),
        "mateo",
        NOW,
        NOW.plusSeconds(600));
  }
}
