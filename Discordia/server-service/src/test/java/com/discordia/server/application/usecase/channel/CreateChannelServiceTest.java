package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.server.application.command.channel.CreateChannelCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreateChannelServiceTest {

  private ChannelRepositoryPort channelRepositoryPort;
  private CategoryRepositoryPort categoryRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private CreateChannelService createChannelService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final String OWNER = "mateo";

  @BeforeEach
  void setUp() {
    channelRepositoryPort = mock(ChannelRepositoryPort.class);
    categoryRepositoryPort = mock(CategoryRepositoryPort.class);
    serverRepositoryPort = mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = mock(RolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    createChannelService =
        new CreateChannelService(
            channelRepositoryPort, categoryRepositoryPort, serverRepositoryPort, verifier(), audit);
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  private ServerPermissionVerifier verifier() {
    return new ServerPermissionVerifier(
        serverMemberRepositoryPort,
        memberRoleRepositoryPort,
        rolePermissionRepositoryPort,
        org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
        serverRepositoryPort,
        Clock.systemUTC());
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }

  @Test
  void shouldCreateChannelWhenNotExists() {
    CreateChannelCommand command =
        new CreateChannelCommand(SERVER_ID, CATEGORY_ID, "general", Channel.ChannelType.TEXT);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category()));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findMaxPositionByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(-1);
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result = createChannelService.execute(command, OWNER);

    assertThat(result).isNotNull();
    assertThat(result.name()).isEqualTo("general");
    assertThat(result.topic()).isNull();
    assertThat(result.serverId()).isEqualTo(SERVER_ID);
    assertThat(result.position()).isZero();

    ArgumentCaptor<Channel> captor = ArgumentCaptor.forClass(Channel.class);
    verify(channelRepositoryPort).save(captor.capture());
    assertThat(captor.getValue().name()).isEqualTo("general");

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    assertThat(auditCaptor.getValue().serverId()).isEqualTo(SERVER_ID);
    assertThat(auditCaptor.getValue().actor()).isEqualTo(OWNER);
    assertThat(auditCaptor.getValue().action()).isEqualTo(ModerationAction.CHANNEL_CREATED);
    assertThat(auditCaptor.getValue().target()).isEqualTo("general");
  }

  @Test
  void shouldThrowExceptionWhenChannelAlreadyExists() {
    CreateChannelCommand command =
        new CreateChannelCommand(SERVER_ID, CATEGORY_ID, "general", Channel.ChannelType.TEXT);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category()));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(true);

    assertThatThrownBy(() -> createChannelService.execute(command, OWNER))
        .isInstanceOf(ChannelAlreadyExistsException.class)
        .hasMessageContaining("already exists");

    verify(channelRepositoryPort, never()).save(any());
  }

  private Category category() {
    Instant now = Instant.now();
    return new Category(CATEGORY_ID, SERVER_ID, "general", 0, now, OWNER, now, OWNER, null, null);
  }
}
