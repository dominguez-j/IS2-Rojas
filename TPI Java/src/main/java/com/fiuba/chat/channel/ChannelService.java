package com.fiuba.chat.channel;

import com.fiuba.chat.channel.dto.*;
import com.fiuba.chat.channel.exception.DuplicateChannelException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChannelService {

    private final ChannelRepository channelRepository;

    @Transactional
    public ChannelResponse createChannel(CreateChannelRequest request) {
        String cleanName = request.getName().trim();
        if (channelRepository.existsByNameIgnoreCase(cleanName)) {
            throw new DuplicateChannelException("Channel name already exists: " + cleanName);
        }

        Channel channel = Channel.builder().name(cleanName).build();

        Channel savedChannel = channelRepository.save(channel);
        return mapToResponse(savedChannel);
    }

    @Transactional(readOnly = true)
    public List<ChannelResponse> getAllChannels() {
        return channelRepository.findAllByOrderByCreatedAtAsc().stream()
                .map(this::mapToResponse)
                .toList();
    }

    private ChannelResponse mapToResponse(Channel channel) {
        return ChannelResponse.builder()
                .id(channel.getId())
                .name(channel.getName())
                .createdAt(channel.getCreatedAt())
                .build();
    }
}
