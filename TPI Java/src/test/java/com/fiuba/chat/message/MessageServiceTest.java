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
        assertThat(messages.get(0).id()).isEqualTo(first.id());
        assertThat(messages.get(0).content()).isEqualTo("primero");
        assertThat(messages.get(1).id()).isEqualTo(second.id());
        assertThat(messages.get(1).content()).isEqualTo("segundo");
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

        assertThat(response.id()).isNotNull();
        assertThat(response.channelId()).isEqualTo(channelId);
        assertThat(response.authorId()).isEqualTo(5L);
        assertThat(response.content()).isEqualTo("hola a todos!");
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.editedAt()).isNull();
    }

    @Test
    void handleSendOrEditMessage_TrimsContentOnCreate() {
        SendOrEditMessageEvent event = new SendOrEditMessageEvent(null, 5L, "  con espacios  ");

        MessageResponse response = messageService.handleSendOrEditMessage(channelId, event);

        assertThat(response.content()).isEqualTo("con espacios");
    }

    @Test
    void handleSendOrEditMessage_WithMatchingAuthor_EditsMessage() {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));

        MessageResponse edited =
                messageService.handleSendOrEditMessage(
                        channelId,
                        new SendOrEditMessageEvent(created.id(), 3L, "mensaje corregido"));

        assertThat(edited.id()).isEqualTo(created.id());
        assertThat(edited.content()).isEqualTo("mensaje corregido");
        assertThat(edited.createdAt()).isEqualTo(created.createdAt());
        assertThat(edited.editedAt()).isNotNull();

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().content()).isEqualTo("mensaje corregido");
    }

    @Test
    void handleSendOrEditMessage_WithDifferentAuthor_ThrowsException() {
        MessageResponse created =
                messageService.handleSendOrEditMessage(
                        channelId, new SendOrEditMessageEvent(null, 3L, "mensaje original"));

        SendOrEditMessageEvent editByOtherAuthor =
                new SendOrEditMessageEvent(created.id(), 999L, "intento de edición ajena");

        assertThatThrownBy(
                        () -> messageService.handleSendOrEditMessage(channelId, editByOtherAuthor))
                .isInstanceOf(MessageEventException.class);

        List<MessageResponse> history = messageService.getMessagesByChannelId(channelId);
        assertThat(history.getFirst().content()).isEqualTo("mensaje original");
        assertThat(history.getFirst().editedAt()).isNull();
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
                new SendOrEditMessageEvent(messageInOtherChannel.id(), 1L, "no debería aplicar");

        assertThatThrownBy(
                        () -> messageService.handleSendOrEditMessage(channelId, crossChannelEdit))
                .isInstanceOf(MessageEventException.class);
    }
}
