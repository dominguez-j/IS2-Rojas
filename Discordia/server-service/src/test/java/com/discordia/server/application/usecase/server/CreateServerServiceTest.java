package com.discordia.server.application.usecase.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.CreateServerCommand;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.BlockedWordSeedPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerBlockedWord;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class CreateServerServiceTest {

  @Mock private ServerRepositoryPort serverRepositoryPort;
  @Mock private ChannelRepositoryPort channelRepositoryPort;
  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;
  @Mock private RoleRepositoryPort roleRepositoryPort;
  @Mock private MemberRoleRepositoryPort memberRoleRepositoryPort;
  @Mock private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  @Mock private BlockedWordRepositoryPort blockedWordRepositoryPort;
  @Mock private BlockedWordSeedPort blockedWordSeedPort;

  @Mock private ObjectProvider<PushPermissionChanges> pushPermissionChanges;
  @InjectMocks private CreateServerService createServerService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";
  private static final Role EVERYONE_ROLE =
      new Role(
          1L,
          SERVER_ID,
          Role.EVERYONE_NAME,
          "#99AAB5",
          Role.EVERYONE_POSITION,
          Instant.now(),
          OWNER_USERNAME,
          Instant.now(),
          OWNER_USERNAME,
          null,
          null);

  @Test
  void shouldCreateServerSuccessfully() {
    CreateServerCommand command =
        new CreateServerCommand("Comunidad Dev", "Servidor de pruebas", OWNER_USERNAME);
    Server savedServer =
        new Server(
            SERVER_ID,
            "Comunidad Dev",
            "Servidor de pruebas",
            OWNER_USERNAME,
            1L,
            Instant.now(),
            OWNER_USERNAME,
            Instant.now(),
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.save(any(Server.class))).thenReturn(savedServer);
    when(roleRepositoryPort.save(any(Role.class))).thenReturn(EVERYONE_ROLE);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.save(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result = createServerService.execute(command);

    assertNotNull(result);
    assertEquals(SERVER_ID, result.serverId());
    assertEquals("Comunidad Dev", result.name());
    assertEquals(1L, result.defaultRoleId());
    verify(serverRepositoryPort, times(2)).save(any(Server.class));
    verify(roleRepositoryPort).save(any(Role.class));
    verify(memberRoleRepositoryPort).save(any(MemberRole.class));
    verify(serverMemberRepositoryPort)
        .save(new ServerMember(SERVER_ID, OWNER_USERNAME, savedServer.createdAt()));
    verify(channelRepositoryPort, times(2)).save(any(Channel.class));
    // @everyone arranca con el set fijo: ver, escribir, reaccionar y conectarse a voz.
    verify(rolePermissionRepositoryPort, times(4)).save(any());
    verify(blockedWordRepositoryPort)
        .replace(
            eq(SERVER_ID),
            argThat(
                words ->
                    words.stream()
                        .map(ServerBlockedWord::word)
                        .toList()
                        .equals(LibraryBlockedWords.WORDS)));
  }

  @Test
  void shouldCreateLibraryBlockedWordsWhenServerCreated() {
    CreateServerCommand command =
        new CreateServerCommand("Comunidad Dev", "Servidor de pruebas", OWNER_USERNAME);
    Server savedServer =
        new Server(
            SERVER_ID,
            "Comunidad Dev",
            "Servidor de pruebas",
            OWNER_USERNAME,
            null,
            Instant.now(),
            OWNER_USERNAME,
            Instant.now(),
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.save(any(Server.class))).thenReturn(savedServer);
    when(roleRepositoryPort.save(any(Role.class))).thenReturn(EVERYONE_ROLE);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.save(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    createServerService.execute(command);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ServerBlockedWord>> captor = ArgumentCaptor.forClass(List.class);
    verify(blockedWordRepositoryPort).replace(eq(SERVER_ID), captor.capture());

    List<ServerBlockedWord> words = captor.getValue();
    assertEquals(LibraryBlockedWords.WORDS.size(), words.size());
    assertEquals(LibraryBlockedWords.WORDS, words.stream().map(ServerBlockedWord::word).toList());
    words.forEach(word -> assertEquals(SERVER_ID, word.serverId()));
  }

  @Test
  void shouldCreateDefaultChannelsWhenServerCreated() {
    CreateServerCommand command =
        new CreateServerCommand("Comunidad Dev", "Servidor de pruebas", OWNER_USERNAME);
    Server savedServer =
        new Server(
            SERVER_ID,
            "Comunidad Dev",
            "Servidor de pruebas",
            OWNER_USERNAME,
            null,
            Instant.now(),
            OWNER_USERNAME,
            Instant.now(),
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.save(any(Server.class))).thenReturn(savedServer);
    when(roleRepositoryPort.save(any(Role.class))).thenReturn(EVERYONE_ROLE);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.save(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    createServerService.execute(command);

    ArgumentCaptor<Channel> captor = ArgumentCaptor.forClass(Channel.class);
    verify(channelRepositoryPort, times(2)).save(captor.capture());

    Channel textChannel = captor.getAllValues().getFirst();
    assertEquals("general", textChannel.name());
    assertEquals(ChannelType.TEXT, textChannel.type());
    assertEquals(SERVER_ID, textChannel.serverId());

    Channel voiceChannel = captor.getAllValues().get(1);
    assertEquals("General", voiceChannel.name());
    assertEquals(ChannelType.VOICE, voiceChannel.type());
    assertEquals(SERVER_ID, voiceChannel.serverId());
  }
}
