package com.fiuba.chat.channel;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.common.AbstractControllerTest;
import com.fiuba.chat.message.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class ChannelControllerTest extends AbstractControllerTest {

    @Autowired private ChannelService channelService;
    @Autowired private ChannelRepository channelRepository;
    @Autowired private MessageRepository messageRepository;

    @BeforeEach
    void setUp() {
        messageRepository.deleteAll();
        channelRepository.deleteAll();
    }

    @Test
    void createChannel_Success() throws Exception {
        CreateChannelRequest request = new CreateChannelRequest("general");

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("general"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{}",
                "{\"name\": 123}",
                "{\"name\": true}",
                "{\"name\": 12.34}",
                "\"general\"",
                "{\"name\": \"canal\\u0000invalido\"}"
            })
    void createChannel_InvalidPayloads_Returns400ProblemJson(String body) throws Exception {
        if (body.isEmpty()) {
            body = objectMapper.writeValueAsString(new CreateChannelRequest(""));
        }
        mockMvc.perform(post("/channels").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createChannel_NameTooLong_Returns400ProblemJson() throws Exception {
        CreateChannelRequest request = new CreateChannelRequest("a".repeat(51));

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON));
    }

    @Test
    void createChannel_DuplicateNameCaseInsensitive_Returns400ProblemJson() throws Exception {
        channelService.createChannel(new CreateChannelRequest("General"));

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new CreateChannelRequest("general"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("general")));
    }

    @Test
    void getAllChannels_ReturnsOrderedList() throws Exception {
        channelService.createChannel(new CreateChannelRequest("canal-1"));
        channelService.createChannel(new CreateChannelRequest("canal-2"));

        mockMvc.perform(get("/channels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].name").value("canal-1"))
                .andExpect(jsonPath("$.data[1].name").value("canal-2"));
    }

    @Test
    void channelsCollection_UnsupportedMethods_Returns405ProblemJson() throws Exception {
        mockMvc.perform(put("/channels")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(patch("/channels")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/channels")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void requests_TriggerRemainingExceptionHandlers() throws Exception {
        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_XML)
                                .content("<name>general</name>"))
                .andExpect(status().isUnsupportedMediaType());

        mockMvc.perform(get("/non-existent-endpoint-xyz")).andExpect(status().isNotFound());
    }
}
