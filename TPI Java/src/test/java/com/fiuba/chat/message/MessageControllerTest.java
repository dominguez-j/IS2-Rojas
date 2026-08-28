package com.fiuba.chat.message;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fiuba.chat.channel.ChannelService;
import com.fiuba.chat.channel.dto.*;
import com.fiuba.chat.message.dto.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MessageControllerTest {

    private static final MediaType PROBLEM_JSON =
            MediaType.parseMediaType("application/problem+json");

    @Autowired private MockMvc mockMvc;

    @Autowired private ChannelService channelService;

    @Autowired private MessageService messageService;

    private Long channelId;

    @BeforeEach
    void setUp() {
        ChannelResponse channel = channelService.createChannel(new CreateChannelRequest("general"));
        channelId = channel.getId();
    }

    @Test
    void getMessages_ReturnsOrderedHistory() throws Exception {
        MessageResponse first =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 1L, "hola a todos!"));
        MessageResponse second =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 2L, "buen día!"));

        mockMvc.perform(get("/channels/{channelId}/messages", channelId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].id").value(first.id()))
                .andExpect(jsonPath("$.data[0].channelId").value(channelId))
                .andExpect(jsonPath("$.data[0].authorId").value(1))
                .andExpect(jsonPath("$.data[0].content").value("hola a todos!"))
                .andExpect(jsonPath("$.data[0].editedAt").doesNotExist())
                .andExpect(jsonPath("$.data[1].id").value(second.id()))
                .andExpect(jsonPath("$.data[1].authorId").value(2))
                .andExpect(jsonPath("$.data[1].content").value("buen día!"));
    }

    @Test
    void getMessages_EmptyChannel_ReturnsEmptyList() throws Exception {
        mockMvc.perform(get("/channels/{channelId}/messages", channelId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void getMessages_ChannelNotFound_Returns404ProblemJson() throws Exception {
        long nonExistentChannelId = 999_999L;

        mockMvc.perform(get("/channels/{channelId}/messages", nonExistentChannelId))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(
                        jsonPath("$.instance")
                                .value("/channels/" + nonExistentChannelId + "/messages"));
    }

    @Test
    void getMessages_AfterEdit_ReflectsEditedContentAndEditedAt() throws Exception {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));

        messageService.handleSendOrEditMessage(
                channelId, new SendOrEditMessageEvent(created.id(), 3L, "mensaje corregido"));

        mockMvc.perform(get("/channels/{channelId}/messages", channelId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(created.id()))
                .andExpect(jsonPath("$.data[0].content").value("mensaje corregido"))
                .andExpect(jsonPath("$.data[0].editedAt").isNotEmpty());
    }
}
