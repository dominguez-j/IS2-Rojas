package com.fiuba.chat.message;

import com.fiuba.chat.channel.Channel;
import com.fiuba.chat.channel.ChannelRepository;
import com.fiuba.chat.channel.exception.ChannelNotFoundException;
import com.fiuba.chat.message.dto.MessageResponse;
import com.fiuba.chat.message.dto.SendOrEditMessageEvent;
import com.fiuba.chat.message.exception.MessageEventException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
        if (event.getId() == null) {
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
                        .authorId(event.getAuthorId())
                        .content(event.getContent().trim())
                        .build();

        return MessageResponse.fromEntity(messageRepository.save(message));
    }

    private MessageResponse editMessage(Long channelId, SendOrEditMessageEvent event) {
        Message message =
                messageRepository
                        .findById(event.getId())
                        .filter(m -> m.getChannel().getId().equals(channelId))
                        .orElseThrow(
                                () ->
                                        new MessageEventException(
                                                "Message with id "
                                                        + event.getId()
                                                        + " not found in this channel"));

        if (!message.getAuthorId().equals(event.getAuthorId())) {
            throw new MessageEventException("Only the original author can edit this message");
        }

        message.setContent(event.getContent().trim());
        message.setEditedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));

        return MessageResponse.fromEntity(messageRepository.save(message));
    }
}
