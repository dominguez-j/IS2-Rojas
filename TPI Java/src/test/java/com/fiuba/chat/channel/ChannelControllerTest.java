package com.fiuba.chat.channel;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiuba.chat.channel.dto.CreateChannelRequest;
import com.fiuba.chat.message.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ChannelControllerTest {

    private static final MediaType PROBLEM_JSON =
            MediaType.parseMediaType("application/problem+json");

    @Autowired private MockMvc mockMvc;

    @Autowired private ObjectMapper objectMapper;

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
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.name").value("general"))
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty());
    }

    @Test
    void createChannel_NameExactly50Chars_Returns201() throws Exception {
        String name = "a".repeat(50);
        CreateChannelRequest request = new CreateChannelRequest(name);

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value(name));
    }

    @Test
    void createChannel_EmptyName_Returns400ProblemJson() throws Exception {
        CreateChannelRequest request = new CreateChannelRequest("");

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/channels"));
    }

    @Test
    void createChannel_NullName_Returns400ProblemJson() throws Exception {
        String bodyWithoutName = "{}";

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bodyWithoutName))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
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
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createChannel_DuplicateNameCaseInsensitive_Returns400ProblemJson() throws Exception {
        CreateChannelRequest originalRequest = new CreateChannelRequest("General");

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(originalRequest)))
                .andExpect(status().isCreated());

        CreateChannelRequest duplicateRequest = new CreateChannelRequest("general");

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(duplicateRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail", containsString("general")));
    }

    @Test
    void getAllChannels_ReturnsOrderedList() throws Exception {
        var first = channelService.createChannel(new CreateChannelRequest("canal-1"));
        var second = channelService.createChannel(new CreateChannelRequest("canal-2"));

        mockMvc.perform(get("/channels"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].id").value(first.getId()))
                .andExpect(jsonPath("$.data[0].name").value("canal-1"))
                .andExpect(jsonPath("$.data[1].id").value(second.getId()))
                .andExpect(jsonPath("$.data[1].name").value("canal-2"));
    }

    @Test
    void getAllChannels_EmptyList_Returns200() throws Exception {
        mockMvc.perform(get("/channels"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void createChannel_MalformedJson_Returns400ProblemJson() throws Exception {
        String malformedJson = "{\"name\": ";

        mockMvc.perform(
                        post("/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(malformedJson))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/channels"));
    }
}
