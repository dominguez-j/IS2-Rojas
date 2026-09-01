package com.fiuba.chat.message;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fiuba.chat.channel.ChannelService;
import com.fiuba.chat.channel.dto.ChannelResponse;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.common.AbstractControllerTest;
import com.fiuba.chat.message.dto.MessageResponse;
import com.fiuba.chat.message.dto.SendOrEditMessageEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class MessageControllerTest extends AbstractControllerTest {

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
                .andExpect(jsonPath("$.data[0].id").value(first.getId()))
                .andExpect(jsonPath("$.data[1].id").value(second.getId()));
    }

    @Test
    void getMessages_EmptyChannel_ReturnsEmptyList() throws Exception {
        mockMvc.perform(get("/channels/{channelId}/messages", channelId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void getMessages_ChannelNotFound_Returns404ProblemJson() throws Exception {
        mockMvc.perform(get("/channels/{channelId}/messages", 999_999L))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getMessages_AfterEdit_ReflectsEditedContentAndEditedAt() throws Exception {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));
        messageService.handleSendOrEditMessage(
                channelId, new SendOrEditMessageEvent(created.getId(), 3L, "mensaje corregido"));

        mockMvc.perform(get("/channels/{channelId}/messages", channelId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].content").value("mensaje corregido"))
                .andExpect(jsonPath("$.data[0].editedAt").isNotEmpty());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "abc",
                "0x1F",
                "1.5",
                "1e5",
                "null",
                "true",
                "1 2",
                "1,2",
                "999999999999999999999999999999"
            })
    void getMessages_InvalidChannelIdFormats_Returns400ProblemJson(String invalidId)
            throws Exception {
        mockMvc.perform(get("/channels/{channelId}/messages", invalidId))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void messagesHistory_UnsupportedMethods_Returns405ProblemJson() throws Exception {
        mockMvc.perform(post("/channels/{channelId}/messages", channelId))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(PROBLEM_JSON));

        mockMvc.perform(put("/channels/{channelId}/messages", channelId))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(PROBLEM_JSON));

        mockMvc.perform(delete("/channels/{channelId}/messages", channelId))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(PROBLEM_JSON));
    }
}
