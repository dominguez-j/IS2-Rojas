package com.fiuba.chat.message;

import com.fiuba.chat.channel.Channel;
import com.fiuba.chat.channel.ChannelRepository;
import com.fiuba.chat.channel.exception.ChannelNotFoundException;
import com.fiuba.chat.message.dto.*;
import com.fiuba.chat.message.exception.MessageEventException;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository messageRepository;
    private final ChannelRepository channelRepository;

    @Transactional(readOnly = true)
    public List<MessageResponse> getMessagesByChannelId(Long channelId) {
        if (!channelRepository.existsById(channelId)) {
            throw new ChannelNotFoundException(channelId);
        }

        return messageRepository.findByChannelIdOrderByCreatedAtAscIdAsc(channelId).stream()
                .map(MessageResponse::fromEntity)
                .toList();
    }

    @Transactional
    public MessageResponse handleSendOrEditMessage(Long channelId, SendOrEditMessageEvent event) {
        if (event.id() == null) {
            return createMessage(channelId, event);
        }
        return editMessage(channelId, event);
    }

    private MessageResponse createMessage(Long channelId, SendOrEditMessageEvent event) {
        Channel channel =
                channelRepository
                        .findById(channelId)
                        .orElseThrow(() -> new ChannelNotFoundException(channelId));

        Message message =
                Message.builder()
                        .channel(channel)
                        .authorId(event.authorId())
                        .content(event.content().trim())
                        .build();

        return MessageResponse.fromEntity(messageRepository.save(message));
    }

    private MessageResponse editMessage(Long channelId, SendOrEditMessageEvent event) {
        Message message =
                messageRepository
                        .findById(event.id())
                        .filter(m -> m.getChannel().getId().equals(channelId))
                        .orElseThrow(
                                () ->
                                        new MessageEventException(
                                                "Message with id "
                                                        + event.id()
                                                        + " not found in this channel"));

        if (!message.getAuthorId().equals(event.authorId())) {
            throw new MessageEventException("Only the original author can edit this message");
        }

        message.setContent(event.content().trim());
        message.setEditedAt(Instant.now());

        return MessageResponse.fromEntity(messageRepository.save(message));
    }
}
