package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.ListChannelMentionTargetsCommand;
import com.discordia.server.application.port.in.channel.GetChannelAuthorizationUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.application.result.channel.ChannelMentionTargets;
import com.discordia.server.application.result.channel.MentionTarget;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListChannelMentionTargetsServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER = "mateo";
  private static final String ACTOR = "lucia";
  private static final Long MODERATOR_ROLE_ID = 7L;
  private static final Long STAFF_ROLE_ID = 8L;
  private static final Long EVERYONE_ROLE_ID = 1L;

  private ChannelRepositoryPort channels;
  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private RoleRepositoryPort roles;
  private MemberRoleRepositoryPort memberRoles;
  private ServerPermissionVerifier permissionVerifier;
  private ChannelPermissionResolver channelPermissions;
  private GetChannelAuthorizationUseCase channelAuthorization;
  private ListChannelMentionTargetsService service;

  @BeforeEach
  void setUp() {
    channels = mock(ChannelRepositoryPort.class);
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    roles = mock(RoleRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    channelPermissions = mock(ChannelPermissionResolver.class);
    channelAuthorization = mock(GetChannelAuthorizationUseCase.class);
    service =
        new ListChannelMentionTargetsService(
            channels,
            servers,
            members,
            roles,
            memberRoles,
            permissionVerifier,
            channelPermissions,
            channelAuthorization);
  }

  @Test
  void shouldRejectAnAuthorWhoCannotViewTheChannel() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(channelAuthorization.execute(any()))
        .thenReturn(
            new ChannelAuthorization(CHANNEL_ID, SERVER_ID, ChannelType.TEXT, Set.of(), List.of()));

    assertThatThrownBy(
            () -> service.execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, ACTOR)))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessageContaining(ACTOR);

    verifyNoInteractions(servers, members, roles, memberRoles, permissionVerifier);
  }

  @Test
  void shouldListVisibleMembersAndTheirMentionableRoles() {
    givenChannelWithVisibleMembers();
    givenRolesAndAssignments();

    ChannelMentionTargets targets =
        service.execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, ACTOR));

    assertThat(targets.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(targets.serverId()).isEqualTo(SERVER_ID);
    assertThat(targets.canMentionEveryone()).isFalse();
    assertThat(targets.roles()).containsExactly("Moderador", "Staff Senior");
    assertThat(targets.members())
        .extracting(MentionTarget::username)
        .containsExactly("bruno", "lucia", "mateo");
    assertThat(targets.members())
        .extracting(MentionTarget::roles)
        .containsExactly(List.of(), List.of("Moderador", "Staff Senior"), List.of("Moderador"));
  }

  @Test
  void shouldIncludeTheOwnerEvenWhenTheMembershipListOmitsThem() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(channelAuthorization.execute(any()))
        .thenReturn(
            new ChannelAuthorization(
                CHANNEL_ID,
                SERVER_ID,
                ChannelType.TEXT,
                Set.of(Permission.VIEW_CHANNELS),
                List.of()));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(members.findByServerId(SERVER_ID)).thenReturn(List.of(member(ACTOR)));
    when(permissionVerifier.permissionsOfMembers(eq(server()), any()))
        .thenReturn(
            Map.of(
                ACTOR, EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                OWNER, EffectivePermissions.of(List.of(Permission.ADMINISTRATOR))));
    when(channelPermissions.resolveForMembers(any(), any()))
        .thenReturn(
            Map.of(
                ACTOR, EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                OWNER, EffectivePermissions.of(List.of(Permission.ADMINISTRATOR))));
    when(roles.findByServerId(SERVER_ID)).thenReturn(List.of(everyoneRole()));
    when(memberRoles.findByServerIdAndDeletedAtIsNull(SERVER_ID)).thenReturn(List.of());

    ChannelMentionTargets targets =
        service.execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, ACTOR));

    assertThat(targets.members()).extracting(MentionTarget::username).containsExactly(ACTOR, OWNER);
  }

  @Test
  void shouldReportMentionEveryoneWhenTheAuthorHasThePermission() {
    givenChannelWithVisibleMembers();
    givenRolesAndAssignments();
    when(channelAuthorization.execute(any()))
        .thenReturn(
            new ChannelAuthorization(
                CHANNEL_ID,
                SERVER_ID,
                ChannelType.TEXT,
                Set.of(Permission.VIEW_CHANNELS, Permission.MENTION_EVERYONE),
                List.of()));

    assertThat(
            service
                .execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, ACTOR))
                .canMentionEveryone())
        .isTrue();
  }

  @Test
  void shouldReportMentionEveryoneForAdministrators() {
    givenChannelWithVisibleMembers();
    givenRolesAndAssignments();
    when(permissionVerifier.permissionsOfMembers(eq(server()), any()))
        .thenReturn(
            Map.of(
                ACTOR,
                EffectivePermissions.of(List.of(Permission.ADMINISTRATOR)),
                "bruno",
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                OWNER,
                EffectivePermissions.of(List.of(Permission.ADMINISTRATOR))));
    when(channelAuthorization.execute(any()))
        .thenReturn(
            new ChannelAuthorization(
                CHANNEL_ID,
                SERVER_ID,
                ChannelType.TEXT,
                Set.of(Permission.ADMINISTRATOR),
                List.of()));

    assertThat(
            service
                .execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, ACTOR))
                .canMentionEveryone())
        .isTrue();
  }

  @Test
  void shouldNormalizeTheUsernameAndRejectInvalidOnes() {
    assertThatThrownBy(() -> service.execute(new ListChannelMentionTargetsCommand(CHANNEL_ID, "x")))
        .isInstanceOf(InvalidUsernameException.class);
  }

  private void givenChannelWithVisibleMembers() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(channelAuthorization.execute(any()))
        .thenReturn(
            new ChannelAuthorization(
                CHANNEL_ID,
                SERVER_ID,
                ChannelType.TEXT,
                Set.of(Permission.VIEW_CHANNELS),
                List.of()));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(members.findByServerId(SERVER_ID))
        .thenReturn(List.of(member(ACTOR), member("bruno"), member(OWNER), member("nora")));
    when(permissionVerifier.permissionsOfMembers(eq(server()), any()))
        .thenReturn(
            Map.of(
                ACTOR,
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                "bruno",
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                OWNER,
                EffectivePermissions.of(List.of(Permission.ADMINISTRATOR)),
                "nora",
                EffectivePermissions.none()));
    when(channelPermissions.resolveForMembers(any(), any()))
        .thenReturn(
            Map.of(
                ACTOR,
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                "bruno",
                EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)),
                OWNER,
                EffectivePermissions.of(List.of(Permission.ADMINISTRATOR)),
                "nora",
                EffectivePermissions.none()));
  }

  private void givenRolesAndAssignments() {
    when(roles.findByServerId(SERVER_ID))
        .thenReturn(
            List.of(
                everyoneRole(),
                role(MODERATOR_ROLE_ID, "Moderador"),
                role(STAFF_ROLE_ID, "Staff Senior")));
    MemberRole actorModerator = assignment(ACTOR, MODERATOR_ROLE_ID);
    MemberRole actorStaff = assignment(ACTOR, STAFF_ROLE_ID);
    MemberRole actorEveryone = assignment(ACTOR, EVERYONE_ROLE_ID);
    MemberRole ownerModerator = assignment(OWNER, MODERATOR_ROLE_ID);
    MemberRole noraModerator = assignment("nora", MODERATOR_ROLE_ID);
    when(memberRoles.findByServerIdAndDeletedAtIsNull(SERVER_ID))
        .thenReturn(
            List.of(actorModerator, actorStaff, actorEveryone, ownerModerator, noraModerator));
  }

  private Server server() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    return new Server(SERVER_ID, "Orbs", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }

  private Channel channel() {
    Instant now = Instant.now();
    return new Channel(
        CHANNEL_ID,
        SERVER_ID,
        null,
        0,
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

  private ServerMember member(String username) {
    return new ServerMember(SERVER_ID, username, Instant.now());
  }

  private Role everyoneRole() {
    return role(EVERYONE_ROLE_ID, Role.EVERYONE_NAME);
  }

  private Role role(Long roleId, String name) {
    Instant now = Instant.now();
    int position = Role.EVERYONE_NAME.equals(name) ? Role.EVERYONE_POSITION : 1;
    return new Role(
        roleId, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }

  private MemberRole assignment(String username, Long roleId) {
    MemberRole assignment = mock(MemberRole.class);
    when(assignment.memberUsername()).thenReturn(username);
    when(assignment.roleId()).thenReturn(roleId);
    return assignment;
  }
}
