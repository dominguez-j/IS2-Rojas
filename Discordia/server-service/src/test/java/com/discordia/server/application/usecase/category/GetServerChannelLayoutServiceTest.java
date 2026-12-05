package com.discordia.server.application.usecase.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.category.GetServerChannelLayoutCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.category.ChannelWithPermissions;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetServerChannelLayoutServiceTest {

  private CategoryRepositoryPort categoryRepositoryPort;
  private ChannelRepositoryPort channelRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;
  private ServerMuteRepositoryPort serverMuteRepositoryPort;
  private GetServerChannelLayoutService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_1 = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final UUID CATEGORY_2 = UUID.fromString("00000000-0000-0000-0000-000000000011");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long EVERYONE_ROLE_ID = 7L;

  @BeforeEach
  void setUp() {
    categoryRepositoryPort = org.mockito.Mockito.mock(CategoryRepositoryPort.class);
    channelRepositoryPort = org.mockito.Mockito.mock(ChannelRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    channelRolePermissionRepositoryPort =
        org.mockito.Mockito.mock(ChannelRolePermissionRepositoryPort.class);
    serverMuteRepositoryPort = org.mockito.Mockito.mock(ServerMuteRepositoryPort.class);
    // Verifier y resolver reales: el layout filtra con el mismo cálculo que la autorización de
    // canal, y estos tests lo cubren de punta a punta en vez de mockear el resultado.
    service =
        new GetServerChannelLayoutService(
            categoryRepositoryPort,
            channelRepositoryPort,
            serverRepositoryPort,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                serverMuteRepositoryPort,
                serverRepositoryPort,
                Clock.systemUTC()),
            new ChannelPermissionResolver(
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                channelRolePermissionRepositoryPort));
  }

  @Test
  void shouldGroupChannelsByCategoryAndKeepGeneralSeparated() {
    Category cat1 = category(CATEGORY_1, "general", 0);
    Category cat2 = category(CATEGORY_2, "voice", 1);
    Channel cat1First = channel("a", CATEGORY_1, 0);
    Channel cat1Second = channel("b", CATEGORY_1, 1);
    Channel cat2First = channel("c", CATEGORY_2, 0);
    Channel generalSecond = channel("z", null, 1);
    Channel generalFirst = channel("y", null, 0);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(cat1, cat2));
    when(channelRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(cat1Second, cat2First, generalSecond, cat1First, generalFirst));

    ServerChannelLayout layout =
        service.execute(new GetServerChannelLayoutCommand(SERVER_ID, OWNER));

    assertThat(layout.categories()).hasSize(2);
    assertThat(layout.categories().get(0).category().categoryId()).isEqualTo(CATEGORY_1);
    assertThat(layout.categories().get(0).channels())
        .extracting(group -> group.channel().name())
        .containsExactly("a", "b");
    assertThat(layout.categories().get(1).channels())
        .extracting(group -> group.channel().name())
        .containsExactly("c");
    assertThat(layout.uncategorized())
        .extracting(channel -> channel.channel().name())
        .containsExactly("y", "z");
    // Cada canal viaja con los permisos del viewer: para el dueño es administrator.
    assertThat(layout.uncategorized())
        .allSatisfy(channel -> channel.viewerPermissions().grants(Permission.ADMINISTRATOR));
  }

  /**
   * Un canal con la vista revocada para el rol del miembro no aparece en su layout, ni siquiera
   * dentro de la categoría: el sidebar no debe pintar lo que el usuario no puede abrir.
   */
  @Test
  void shouldLeaveOutOfTheLayoutTheChannelsTheMemberCannotView() {
    Category cat1 = category(CATEGORY_1, "general", 0);
    Channel visible = channel("visible", CATEGORY_1, 0);
    Channel hidden = channel("oculto", CATEGORY_1, 1);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(cat1));
    when(channelRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(visible, hidden));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, EVERYONE_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(EVERYONE_ROLE_ID)))
        .thenReturn(
            List.of(RolePermission.grant(EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(
            hidden.channelId(), EVERYONE_ROLE_ID))
        .thenReturn(
            List.of(
                ChannelRolePermission.grant(
                        hidden.channelId(), EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
                    .revoke(OWNER)));

    ServerChannelLayout layout =
        service.execute(new GetServerChannelLayoutCommand(SERVER_ID, MEMBER));

    assertThat(layout.categories()).hasSize(1);
    assertThat(layout.categories().get(0).channels())
        .extracting(group -> group.channel().name())
        .containsExactly("visible");
    // El canal oculto no solo sale del layout: sigue sin permisos reportados.
    assertThat(layout.uncategorized()).isEmpty();
  }

  /**
   * El silencio vigente atraviesa los overrides: el canal visible del miembro silenciado reporta
   * sus permisos sin `send_messages`, que es lo que la UI usa para bloquear el composer.
   */
  @Test
  void shouldRevokeSendMessagePermissionsOfMutedMembersAtChannelLevel() {
    Category cat1 = category(CATEGORY_1, "general", 0);
    Channel visible = channel("visible", CATEGORY_1, 0);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(cat1));
    when(channelRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(visible));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, EVERYONE_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(EVERYONE_ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.SEND_MESSAGES, OWNER)));
    Instant now = Instant.now();
    when(serverMuteRepositoryPort.findActive(eq(SERVER_ID), eq(MEMBER), any()))
        .thenReturn(Optional.of(ServerMute.of(SERVER_ID, MEMBER, OWNER, now, now.plusSeconds(60))));

    ServerChannelLayout layout =
        service.execute(new GetServerChannelLayoutCommand(SERVER_ID, MEMBER));

    ChannelWithPermissions reported = layout.categories().get(0).channels().get(0);
    assertThat(reported.channel().channelId()).isEqualTo(visible.channelId());
    assertThat(reported.viewerPermissions().grants(Permission.VIEW_CHANNELS)).isTrue();
    assertThat(reported.viewerPermissions().grants(Permission.SEND_MESSAGES)).isFalse();
  }

  /** El no miembro no ve ningún canal, pero el layout sale vacío en lugar de 403/404. */
  @Test
  void shouldReturnAnEmptyLayoutForANonMember() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(category(CATEGORY_1, "general", 0)));
    when(channelRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(channel("general", null, 0)));

    ServerChannelLayout layout =
        service.execute(new GetServerChannelLayoutCommand(SERVER_ID, "intruso"));

    assertThat(layout.categories().get(0).channels()).isEmpty();
    assertThat(layout.uncategorized()).isEmpty();
  }

  /** Sin servidor el layout sigue saliendo vacío (el contrato no cambió a 404). */
  @Test
  void shouldReturnAnEmptyLayoutWhenServerDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    ServerChannelLayout layout =
        service.execute(new GetServerChannelLayoutCommand(SERVER_ID, OWNER));

    assertThat(layout.categories()).isEmpty();
    assertThat(layout.uncategorized()).isEmpty();
  }

  private Category category(UUID id, String name, int position) {
    Instant now = Instant.now();
    return new Category(id, SERVER_ID, name, position, now, OWNER, now, OWNER, null, null);
  }

  private Channel channel(String name, UUID categoryId, int position) {
    Instant now = Instant.now();
    return new Channel(
        UUID.randomUUID(),
        SERVER_ID,
        categoryId,
        position,
        name,
        null,
        ChannelType.TEXT,
        now,
        OWNER,
        now,
        OWNER,
        null,
        null);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
