package com.fiuba.chat.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fiuba.chat.channel.dto.*;
import com.fiuba.chat.channel.exception.DuplicateChannelException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ChannelServiceTest {

    @Autowired private ChannelService channelService;

    @Autowired private ChannelRepository channelRepository;

    @Test
    void createChannel_Success() {
        CreateChannelRequest request = new CreateChannelRequest("general");

        ChannelResponse response = channelService.createChannel(request);

        assertThat(response.getId()).isNotNull();
        assertThat(response.getName()).isEqualTo("general");
        assertThat(response.getCreatedAt()).isNotNull();
        assertThat(channelRepository.existsByNameIgnoreCase("general")).isTrue();
    }

    @Test
    void createChannel_DuplicateName_ThrowsException() {
        CreateChannelRequest request = new CreateChannelRequest("random");
        channelService.createChannel(request);

        assertThatThrownBy(() -> channelService.createChannel(request))
                .isInstanceOf(DuplicateChannelException.class)
                .hasMessageContaining("random");
    }

    @Test
    void getAllChannels_ReturnsOrderedList() {
        channelService.createChannel(new CreateChannelRequest("canal-a"));
        channelService.createChannel(new CreateChannelRequest("canal-b"));

        List<ChannelResponse> channels = channelService.getAllChannels();

        assertThat(channels).hasSize(2);
        assertThat(channels.get(0).getName()).isEqualTo("canal-a");
        assertThat(channels.get(1).getName()).isEqualTo("canal-b");
    }

    @Test
    void getAllChannels_NoChannels_ReturnsEmptyList() {
        assertThat(channelService.getAllChannels()).isEmpty();
    }

    @Test
    void createChannel_DuplicateNameCaseInsensitive_ThrowsException() {
        channelService.createChannel(new CreateChannelRequest("General"));

        assertThatThrownBy(() -> channelService.createChannel(new CreateChannelRequest("general")))
                .isInstanceOf(DuplicateChannelException.class);
    }
}
