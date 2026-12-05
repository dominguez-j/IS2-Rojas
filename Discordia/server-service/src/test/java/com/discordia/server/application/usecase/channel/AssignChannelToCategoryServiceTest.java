package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.AssignChannelToCategoryCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.category.CategoryServerMismatchException;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssignChannelToCategoryServiceTest {

  private ChannelRepositoryPort channelRepositoryPort;
  private CategoryRepositoryPort categoryRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ChannelOrderingService channelOrderingService;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;
  private AssignChannelToCategoryService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID OTHER_SERVER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long MANAGER_ROLE_ID = 7L;

  @BeforeEach
  void setUp() {
    channelRepositoryPort = org.mockito.Mockito.mock(ChannelRepositoryPort.class);
    categoryRepositoryPort = org.mockito.Mockito.mock(CategoryRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    channelRolePermissionRepositoryPort =
        org.mockito.Mockito.mock(ChannelRolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    // Servicio de orden real (con spy para seguir verificando reindex): el rango visible que pide
    // el cliente se mapea al slot global con la misma lógica que corre en producción.
    channelOrderingService =
        org.mockito.Mockito.spy(
            new ChannelOrderingService(
                channelRepositoryPort,
                new ChannelPermissionResolver(
                    memberRoleRepositoryPort,
                    rolePermissionRepositoryPort,
                    channelRolePermissionRepositoryPort)));
    service =
        new AssignChannelToCategoryService(
            channelRepositoryPort,
            categoryRepositoryPort,
            serverRepositoryPort,
            channelOrderingService,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()));
  }

  @Test
  void shouldAssignChannelToCategoryAtTheEnd() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of());
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER);

    assertThat(result.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(result.position()).isZero();
    verify(channelOrderingService).reindex(SERVER_ID, null, OWNER);
  }

  @Test
  void shouldAssignChannelToCategoryAtGivenPosition() {
    Channel first = channel(UUID.randomUUID(), CATEGORY_ID, 0);
    Channel second = channel(UUID.randomUUID(), CATEGORY_ID, 1);
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of(first, second));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, 1), OWNER);

    assertThat(result.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(result.position()).isEqualTo(1);
  }

  @Test
  void shouldMoveChannelBackToGeneral() {
    Channel general1 = channel(UUID.randomUUID(), null, 0);
    Channel general2 = channel(UUID.randomUUID(), null, 1);
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, CATEGORY_ID, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryIdIsNull("general", SERVER_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findByServerIdAndCategoryIdIsNull(SERVER_ID))
        .thenReturn(List.of(general1, general2));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, null, null), OWNER);

    assertThat(result.categoryId()).isNull();
    assertThat(result.position()).isEqualTo(2);
    verify(channelOrderingService).reindex(SERVER_ID, CATEGORY_ID, OWNER);
  }

  @Test
  void shouldNoOpWhenSameScopeWithoutPosition() {
    Channel current = channel(CHANNEL_ID, CATEGORY_ID, 3);
    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(current));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER);

    assertThat(result.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(result.position()).isEqualTo(3);
    verify(channelOrderingService, never()).reindex(any(), any(), any());
  }

  @Test
  void shouldRejectCategoryFromAnotherServer() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, OTHER_SERVER_ID)));

    assertThatThrownBy(
            () ->
                service.execute(
                    new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER))
        .isInstanceOf(CategoryServerMismatchException.class);
  }

  @Test
  void shouldRejectNonOwner() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));

    assertThatThrownBy(
            () ->
                service.execute(
                    new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void shouldFailWhenCategoryDoesNotExist() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER))
        .isInstanceOf(CategoryNotFoundException.class);
  }

  @Test
  void shouldFailWhenChannelDoesNotExist() {
    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER))
        .isInstanceOf(ChannelNotFoundException.class);
  }

  @Test
  void shouldRejectDuplicatedNameInTargetCategory() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(true);

    assertThatThrownBy(
            () ->
                service.execute(
                    new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, null), OWNER))
        .isInstanceOf(ChannelAlreadyExistsException.class);
  }

  @Test
  void shouldMapVisibleRankToGlobalSlotWhenTheTargetCategoryHasHiddenChannels() {
    // La categoría destino queda [hidden, visibleA, visibleB] en el slot global, pero para lucia
    // (que no ve hidden) la lista visible es [visibleA, visibleB]: pedir la posición 1 tiene que
    // insertar antes de visibleB, en el slot global 2, y no en el 1.
    UUID hiddenId = UUID.randomUUID();
    Channel hidden = channel(hiddenId, CATEGORY_ID, 0);
    Channel visibleA = channel(UUID.randomUUID(), CATEGORY_ID, 1);
    Channel visibleB = channel(UUID.randomUUID(), CATEGORY_ID, 2);
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of(hidden, visibleA, visibleB));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, MANAGER_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(MANAGER_ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(MANAGER_ROLE_ID, Permission.MANAGE_CHANNELS, OWNER),
                RolePermission.grant(MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(hiddenId, MANAGER_ROLE_ID))
        .thenReturn(
            List.of(
                ChannelRolePermission.grant(
                        hiddenId, MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
                    .revoke(OWNER)));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, 1), MEMBER);

    assertThat(result.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(result.position()).isEqualTo(2);
  }

  @Test
  void shouldAppendAfterTheLastVisibleChannelWhenTheRankIsBeyondTheVisibleList() {
    // Para lucia solo existen visibleA y visibleB: pedir la posición 2 (más allá del último
    // visible) agrega el canal al final de la lista completa, igual que antes del filtrado.
    UUID hiddenId = UUID.randomUUID();
    Channel hidden = channel(hiddenId, CATEGORY_ID, 0);
    Channel visibleA = channel(UUID.randomUUID(), CATEGORY_ID, 1);
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, null, 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(categoryRepositoryPort.findById(CATEGORY_ID))
        .thenReturn(Optional.of(category(CATEGORY_ID, SERVER_ID)));
    when(channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
            "general", SERVER_ID, CATEGORY_ID))
        .thenReturn(false);
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of(hidden, visibleA));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, MANAGER_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(MANAGER_ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(MANAGER_ROLE_ID, Permission.MANAGE_CHANNELS, OWNER),
                RolePermission.grant(MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(hiddenId, MANAGER_ROLE_ID))
        .thenReturn(
            List.of(
                ChannelRolePermission.grant(
                        hiddenId, MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
                    .revoke(OWNER)));

    Channel result =
        service.execute(new AssignChannelToCategoryCommand(CHANNEL_ID, CATEGORY_ID, 2), MEMBER);

    assertThat(result.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(result.position()).isEqualTo(2);
  }

  private Channel channel(UUID id, UUID categoryId, int position) {
    Instant now = Instant.now();
    return new Channel(
        id,
        SERVER_ID,
        categoryId,
        position,
        "general",
        null,
        ChannelType.TEXT,
        now,
        OWNER,
        now,
        OWNER,
        null,
        null);
  }

  private Category category(UUID id, UUID serverId) {
    Instant now = Instant.now();
    return new Category(id, serverId, "general", 0, now, OWNER, now, OWNER, null, null);
  }

  private Server server(UUID serverId) {
    Instant now = Instant.now();
    return new Server(serverId, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
