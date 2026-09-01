package com.fiuba.chat.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fiuba.chat.channel.ChannelService;
import com.fiuba.chat.channel.dto.*;
import com.fiuba.chat.channel.exception.ChannelNotFoundException;
import com.fiuba.chat.message.dto.*;
import com.fiuba.chat.message.exception.MessageEventException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class MessageServiceTest {

    @Autowired private MessageService messageService;

    @Autowired private ChannelService channelService;

    private Long channelId;

    @BeforeEach
    void setUp() {
        ChannelResponse channel = channelService.createChannel(new CreateChannelRequest("general"));
        channelId = channel.getId();
    }

    @Test
    void getMessagesByChannelId_NoMessages_ReturnsEmptyList() {
        assertThat(messageService.getMessagesByChannelId(channelId)).isEmpty();
    }

    @Test
    void getMessagesByChannelId_ReturnsOrderedHistory() {
        MessageResponse first =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 1L, "primero"));
        MessageResponse second =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 2L, "segundo"));

        List<MessageResponse> messages = messageService.getMessagesByChannelId(channelId);

        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).getId()).isEqualTo(first.getId());
        assertThat(messages.get(0).getContent()).isEqualTo("primero");
        assertThat(messages.get(1).getId()).isEqualTo(second.getId());
        assertThat(messages.get(1).getContent()).isEqualTo("segundo");
    }

    @Test
    void getMessagesByChannelId_ChannelNotFound_ThrowsException() {
        long nonExistentChannelId = 999_999L;

        assertThatThrownBy(() -> messageService.getMessagesByChannelId(nonExistentChannelId))
                .isInstanceOf(ChannelNotFoundException.class);
    }

    @Test
    void handleSendOrEditMessage_WithoutId_CreatesNewMessage() {
        SendOrEditMessageEvent event = new SendOrEditMessageEvent(null, 5L, "hola a todos!");

        MessageResponse response = messageService.handleSendOrEditMessage(channelId, event);

        assertThat(response.getId()).isNotNull();
        assertThat(response.getChannelId()).isEqualTo(channelId);
        assertThat(response.getAuthorId()).isEqualTo(5L);
        assertThat(response.getContent()).isEqualTo("hola a todos!");
        assertThat(response.getCreatedAt()).isNotNull();
        assertThat(response.getEditedAt()).isNull();
    }

    @Test
    void handleSendOrEditMessage_TrimsContentOnCreate() {
        SendOrEditMessageEvent event = new SendOrEditMessageEvent(null, 5L, "  con espacios  ");

        MessageResponse response = messageService.handleSendOrEditMessage(channelId, event);

        assertThat(response.getContent()).isEqualTo("con espacios");
    }

    @Test
    void handleSendOrEditMessage_WithMatchingAuthor_EditsMessage() {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));

        MessageResponse edited =
                messageService.handleSendOrEditMessage(
                        channelId,
                        new SendOrEditMessageEvent(created.getId(), 3L, "mensaje corregido"));

        assertThat(edited.getId()).isEqualTo(created.getId());
        assertThat(edited.getContent()).isEqualTo("mensaje corregido");
        assertThat(edited.getCreatedAt()).isEqualTo(created.getCreatedAt());
        assertThat(edited.getEditedAt()).isNotNull();

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().getContent()).isEqualTo("mensaje corregido");
    }

    @Test
    void handleSendOrEditMessage_WithDifferentAuthor_ThrowsException() {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));

        SendOrEditMessageEvent editByOtherAuthor =
                new SendOrEditMessageEvent(created.getId(), 999L, "intento de edición ajena");

        assertThatThrownBy(
                        () -> messageService.handleSendOrEditMessage(channelId, editByOtherAuthor))
                .isInstanceOf(MessageEventException.class);

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        assertThat(history.getFirst().getContent()).isEqualTo("mensaje original");
        assertThat(history.getFirst().getEditedAt()).isNull();
    }

    @Test
    void handleSendOrEditMessage_NonExistentMessageId_ThrowsException() {
        SendOrEditMessageEvent editNonExistent =
                new SendOrEditMessageEvent(999_999L, 1L, "esto no debería aplicarse");

        assertThatThrownBy(() -> messageService.handleSendOrEditMessage(channelId, editNonExistent))
                .isInstanceOf(MessageEventException.class);
    }

    @Test
    void handleSendOrEditMessage_MessageIdFromAnotherChannel_ThrowsException() {
        ChannelResponse otherChannel =
                channelService.createChannel(new CreateChannelRequest("otro-canal"));
        MessageResponse messageInOtherChannel =
                messageService.handleSendOrEditMessage(
                        otherChannel.getId(), new SendOrEditMessageEvent(null, 1L, "ajeno"));

        SendOrEditMessageEvent crossChannelEdit =
                new SendOrEditMessageEvent(messageInOtherChannel.getId(), 1L, "no debería aplicar");

        assertThatThrownBy(
                        () -> messageService.handleSendOrEditMessage(channelId, crossChannelEdit))
                .isInstanceOf(MessageEventException.class);
    }

    @Test
    void handleSendOrEditMessage_PreservesTimestampPrecisionAfterPersistence() {
        SendOrEditMessageEvent event =
                new SendOrEditMessageEvent(null, 1L, "test precisión timestamp");

        MessageResponse createdResponse = messageService.handleSendOrEditMessage(channelId, event);

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);

        assertThat(history).hasSize(1);
        MessageResponse persistedResponse = history.getFirst();

        assertThat(persistedResponse.getCreatedAt()).isEqualTo(createdResponse.getCreatedAt());
        assertThat(persistedResponse.getId()).isEqualTo(createdResponse.getId());
    }

    @Test
    void dtos_CoverConstructorsAndAccessors() {
        SendOrEditMessageEvent event2Args = new SendOrEditMessageEvent(1L, "hola");
        assertThat(event2Args.getAuthorId()).isEqualTo(1L);
        assertThat(event2Args.getContent()).isEqualTo("hola");

        SendOrEditMessageEvent eventNoArgs = new SendOrEditMessageEvent();
        eventNoArgs.setId(10L);
        eventNoArgs.setAuthorId(2L);
        eventNoArgs.setContent("test");
        assertThat(eventNoArgs.getId()).isEqualTo(10L);

        MessageResponse resNoArgs = new MessageResponse();
        resNoArgs.setContent("texto");
        assertThat(resNoArgs.getContent()).isEqualTo("texto");
    }
}
